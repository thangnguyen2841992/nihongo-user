package com.thang.nihongo_user.service;

import com.thang.nihongo_user.service.WordGameService.Kind;
import com.thang.nihongo_user.service.WordGameService.Mode;

import java.util.*;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Builds the questions of one round from the course's vocabulary deck or grammar bank. Runs on the server so the
 * browser never sees an answer before the learner has chosen.
 */
final class WordGameQuestions {
    private WordGameQuestions() {}

    /** One question of a round; {@code answer} and {@code note} stay on the server until the learner answers. */
    record Question(String ref, Kind kind, String prompt, String question, String promptLang, String optionLang,
                    List<String> options, String answer, String note) {}

    private static final Pattern KANJI = Pattern.compile("[\\p{IsHan}々]");

    static boolean hasKanji(String text) {
        return text != null && KANJI.matcher(text).find();
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    private static boolean hasReading(VocabularyDeckService.Card card) {
        return !clean(card.reading()).isEmpty() && !clean(card.reading()).equals(clean(card.word()));
    }

    /** The question kinds a card can make in a mode. */
    static List<Kind> kindsFor(VocabularyDeckService.Card card, Mode mode) {
        if (mode == Mode.VOCABULARY)
            return clean(card.word()).isEmpty() || clean(card.meaning()).isEmpty() ? List.of() : List.of(Kind.MEANING, Kind.WORD);
        if (mode == Mode.KANJI && hasKanji(card.word())) {
            List<Kind> kinds = new ArrayList<>(2);
            if (hasReading(card)) kinds.add(Kind.READING);
            if (!clean(card.sinoVietnamese()).isEmpty()) kinds.add(Kind.HAN_VIET);
            return kinds;
        }
        return List.of();
    }

    static String answerOf(VocabularyDeckService.Card card, Kind kind) {
        return switch (kind) {
            case MEANING -> clean(card.meaning());
            case WORD -> clean(card.word());
            case READING -> clean(card.reading());
            case HAN_VIET -> clean(card.sinoVietnamese());
            case GRAMMAR -> "";
        };
    }

    /** Up to three wrong options: same lesson first (harder), then the whole deck; similar size first for readings. */
    private static List<String> distractors(VocabularyDeckService.Card card, Kind kind, List<VocabularyDeckService.Card> deck,
                                            Random random) {
        String answer = answerOf(card, kind);
        Mode mode = kind == Kind.MEANING || kind == Kind.WORD ? Mode.VOCABULARY : Mode.KANJI;
        ToIntFunction<String> size = kind == Kind.HAN_VIET ? text -> text.split("\\s+").length * 4 : String::length;
        List<String> picked = new ArrayList<>(3);
        for (boolean sameUnit : new boolean[]{true, false}) {
            List<String> pool = new ArrayList<>(deck.stream()
                    .filter(other -> !sameUnit || other.unit() == card.unit())
                    .filter(other -> other.number() != card.number() && kindsFor(other, mode).contains(kind))
                    // A word with the same meaning would also be a right answer.
                    .filter(other -> !(kind == Kind.WORD && clean(other.meaning()).equals(clean(card.meaning()))))
                    .map(other -> answerOf(other, kind))
                    .filter(text -> !text.isEmpty() && !text.equals(answer))
                    .collect(Collectors.toCollection(LinkedHashSet::new)));
            Collections.shuffle(pool, random);
            if (kind == Kind.READING || kind == Kind.HAN_VIET)
                pool.sort(Comparator.comparingInt(text -> Math.abs(size.applyAsInt(text) - size.applyAsInt(answer))));
            for (String text : pool) {
                if (picked.size() == 3) return picked;
                if (!picked.contains(text)) picked.add(text);
            }
        }
        return picked;
    }

    private static Question cardQuestion(VocabularyDeckService.Card card, Kind kind, List<VocabularyDeckService.Card> deck,
                                         Random random) {
        String answer = answerOf(card, kind);
        List<String> wrong = distractors(card, kind, deck, random);
        if (answer.isEmpty() || wrong.size() < 3) return null;
        List<String> options = new ArrayList<>(wrong);
        options.add(answer);
        Collections.shuffle(options, random);
        String word = clean(card.word());
        String hanViet = clean(card.sinoVietnamese());
        String note = String.join(" ", List.of(word, hasReading(card) ? clean(card.reading()) : "",
                        hanViet.isEmpty() ? "" : "(" + hanViet + ")", "– " + clean(card.meaning())))
                .replaceAll("\\s+", " ").strip();
        return switch (kind) {
            case MEANING -> new Question(String.valueOf(card.number()), kind, word, "Nghĩa của từ này là gì?", "ja", "vi", options, answer, note);
            case WORD -> new Question(String.valueOf(card.number()), kind, clean(card.meaning()), "Từ tiếng Nhật nào có nghĩa này?", "vi", "ja", options, answer, note);
            case READING -> new Question(String.valueOf(card.number()), kind, word, "Chữ Hán này đọc là gì?", "ja", "ja", options, answer, note);
            default -> new Question(String.valueOf(card.number()), kind, word, "Âm Hán Việt của từ này là gì?", "ja", "vi", options, answer, note);
        };
    }

    /** Vocabulary or kanji questions of one lesson (or of all lessons when unit is null), each card at most once. */
    static List<Question> cards(List<VocabularyDeckService.Card> deck, Mode mode, Integer unit, int count, Random random) {
        List<VocabularyDeckService.Card> candidates = new ArrayList<>(deck.stream()
                .filter(card -> (unit == null || card.unit() == unit) && !kindsFor(card, mode).isEmpty()).toList());
        Collections.shuffle(candidates, random);
        List<Question> questions = new ArrayList<>(count);
        for (var card : candidates) {
            if (questions.size() == count) break;
            List<Kind> kinds = new ArrayList<>(kindsFor(card, mode));
            Collections.shuffle(kinds, random);
            for (Kind kind : kinds) {
                Question question = cardQuestion(card, kind, deck, random);
                if (question != null) {
                    questions.add(question);
                    break;
                }
            }
        }
        return questions;
    }

    /** Single-choice grammar questions (USAGE, FORM); MATCH questions do not fit a timed round. */
    static List<Question> grammar(List<GrammarQuizService.Question> bank, Integer unit, int count, Random random) {
        List<GrammarQuizService.Question> usable = new ArrayList<>(bank.stream()
                .filter(q -> (unit == null || q.unit() == unit) && ("USAGE".equals(q.kind()) || "FORM".equals(q.kind()))
                        && q.options() != null && q.options().size() >= 2 && q.options().contains(q.answer()))
                .toList());
        Collections.shuffle(usable, random);
        return usable.stream().limit(count).map(q -> {
            List<String> options = new ArrayList<>(q.options());
            Collections.shuffle(options, random);
            String note = String.join(" · ", List.of(clean(q.grammar()), clean(q.explanation())).stream()
                    .filter(text -> !text.isEmpty()).toList());
            return new Question(q.id(), Kind.GRAMMAR, q.sentence(), q.prompt(), "ja",
                    "FORM".equals(q.kind()) ? "ja" : "vi", options, q.answer(), note);
        }).toList();
    }
}
