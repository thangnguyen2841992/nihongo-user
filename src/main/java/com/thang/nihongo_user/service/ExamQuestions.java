package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.gamification.ShadowingService;
import com.thang.nihongo_user.service.WordGameService.Mode;
import com.thang.nihongo_user.service.WordGameService.PlayQuestion;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Written and oral questions of a JLPT level for the cultivation tests, whatever courses the learner owns: the textbook decks and
 * grammar banks of N4 and N3, and a set written for N5, which has no textbook deck.
 */
@Service
public class ExamQuestions {
    /** The N5 set: used in tests only, never offered as a course's flashcards or grammar quiz. */
    record Entrance(String id, String title, String level, List<VocabularyDeckService.Card> cards,
                    List<GrammarQuizService.Lesson> lessons, List<GrammarQuizService.Question> questions) {}
    /** How many questions of each kind; the last three are oral: their {@link Asked#speech} is heard, never shown. */
    public record Mix(int vocabulary, int kanji, int grammar, int listening, int dictation, int shadowing) {
        public int oral() { return listening + dictation + shadowing; }
        public int total() { return vocabulary + kanji + grammar + oral(); }
    }
    public static final String LISTENING = "LISTENING", DICTATION = "DICTATION", SHADOWING = "SHADOWING";
    /** {@code speech}: the Japanese to play for an oral question; null for a written one. */
    public record Asked(PlayQuestion question, String speech) {}

    /** The lessons a stage test asks about. */
    private record Range(int from, int to) {
        boolean has(int unit) { return unit >= from && unit <= to; }
    }
    private record Part(Range words, Range grammar, String title) {}
    /** Middle and late stage. The lessons after them come in the tribulation, which asks about the whole level. */
    private static final Map<String, List<Part>> PARTS = Map.of(
            "N4", List.of(new Part(new Range(26, 34), new Range(26, 34), "Bài 26–34"),
                    new Part(new Range(35, 42), new Range(35, 42), "Bài 35–42")),
            "N3", List.of(new Part(new Range(1, 4), new Range(1, 7), "Từ vựng chương 1–4, ngữ pháp bài 1–7"),
                    new Part(new Range(5, 8), new Range(8, 14), "Từ vựng chương 5–8, ngữ pháp bài 8–14")));
    /** Digits and Latin letters are heard and written in too many ways to compare; quotes hold two speakers. */
    private static final Pattern UNFIT = Pattern.compile("[0-9０-９A-Za-zＡ-Ｚａ-ｚ「」『』（）()：:〜~＿/／]");
    private static final int SHORTEST = 8, LONGEST = 25;

    private record Source(List<VocabularyDeckService.Card> cards, List<GrammarQuizService.Question> grammar) {}

    private final Map<String, Source> sources = new HashMap<>();
    Random random = new SecureRandom();

    public ExamQuestions(VocabularyDeckService decks, GrammarQuizService grammar, ObjectMapper mapper) throws IOException {
        Entrance n5;
        try (var input = new ClassPathResource("content/n5-entrance.json").getInputStream()) {
            n5 = mapper.readValue(input, Entrance.class);
        }
        GrammarQuizService.validate(new GrammarQuizService.Bank(n5.id(), n5.title(), n5.level(), n5.questions().size(),
                n5.lessons(), n5.questions()));
        sources.put(n5.level(), new Source(n5.cards(), n5.questions()));
        for (String level : List.of("N4", "N3")) {
            var deck = decks.deckForLevel(level);
            var bank = grammar.bankForLevel(level);
            if (deck != null && bank != null) sources.put(level, new Source(deck.cards(), bank.questions()));
        }
    }

    public boolean available(String level) {
        return sources.containsKey(level);
    }

    /** Whether the level has tests into its middle and late stage. */
    public boolean hasStages(String level) {
        return PARTS.containsKey(level) && available(level);
    }

    /** The lessons of a stage test ({@code stage} 2 or 3), as the learner reads them. */
    public String lessons(String level, int stage) {
        return PARTS.get(level).get(stage - 2).title();
    }

    /** Questions about the whole level, in random order. */
    public List<Asked> pick(String level, Mix mix) {
        return pick(level, source(level), mix);
    }

    /** Questions about the lessons of a stage ({@code stage} 2 or 3), in random order. */
    public List<Asked> pickStage(String level, int stage, Mix mix) {
        Part part = PARTS.get(level).get(stage - 2);
        Source all = source(level);
        return pick(level, new Source(all.cards().stream().filter(card -> part.words().has(card.unit())).toList(),
                all.grammar().stream().filter(q -> part.grammar().has(q.unit())).toList()), mix);
    }

    private Source source(String level) {
        Source source = sources.get(level);
        if (source == null) throw new IllegalArgumentException("No exam questions for " + level);
        return source;
    }

    /** A word or sentence is asked at most once, whatever the kind of question. */
    private List<Asked> pick(String level, Source source, Mix mix) {
        List<WordGameQuestions.Question> written = new ArrayList<>(
                WordGameQuestions.cards(source.cards(), Mode.KANJI, null, mix.kanji(), random));
        Set<String> words = new HashSet<>();
        for (var question : written) words.add(question.ref());
        // Asks for more than needed, then leaves out the words the kanji part already asks about.
        WordGameQuestions.cards(source.cards(), Mode.VOCABULARY, null, mix.vocabulary() + mix.kanji(), random).stream()
                .filter(question -> !words.contains(question.ref())).limit(mix.vocabulary()).forEach(written::add);
        for (var question : written) words.add(question.ref());
        var grammar = WordGameQuestions.grammar(source.grammar(), null, mix.grammar(), random);
        Set<String> asked = new HashSet<>();
        for (var question : grammar) asked.add(question.ref());
        written.addAll(grammar);

        List<Asked> questions = new ArrayList<>();
        for (var q : written) questions.add(new Asked(new PlayQuestion(q.ref(), q.kind().name(), q.prompt(), q.question(),
                q.promptLang(), q.optionLang(), q.options(), q.answer(), q.note()), null));
        questions.addAll(listening(source.cards(), words, mix.listening()));

        // Sentence without spaces -> question; first the grammar bank, then the example sentences of unused words.
        Map<String, Asked> sentences = new LinkedHashMap<>();
        Set<String> known = new HashSet<>();
        for (var q : source.grammar()) {
            String sentence = ShadowingService.grammarSentence(q);
            if (asked.contains(q.id())) known.add(plain(sentence));
            else addSentence(sentences, "gr-" + q.id(), sentence, q.grammar());
        }
        for (var card : source.cards()) if (!words.contains(String.valueOf(card.number())))
            addSentence(sentences, "ex-" + card.number(), card.exampleJapanese(), card.exampleVietnamese());
        sentences.keySet().removeAll(known);
        List<Asked> spoken = new ArrayList<>(sentences.values());
        Collections.shuffle(spoken, random);
        for (int i = 0; i < Math.min(spoken.size(), mix.dictation() + mix.shadowing()); i++) {
            var q = spoken.get(i).question();
            boolean dictation = i < mix.dictation();
            questions.add(new Asked(new PlayQuestion(q.ref(), dictation ? DICTATION : SHADOWING, "",
                    dictation ? "Nghe rồi gõ lại cả câu." : "Nghe rồi nói lại cả câu.", "ja", "ja", List.of(), q.answer(), q.note()), q.answer()));
        }
        if (questions.size() != mix.total()) throw new IllegalStateException("Not enough exam questions for " + level);
        Collections.shuffle(questions, random);
        return questions;
    }

    private static void addSentence(Map<String, Asked> sentences, String ref, String sentence, String note) {
        String text = clean(sentence);
        int length = plain(text).length();
        if (length < SHORTEST || length > LONGEST || UNFIT.matcher(text).find()) return;
        sentences.putIfAbsent(plain(text), new Asked(new PlayQuestion(ref, "", "", "", "ja", "ja", List.of(), text, clean(note)), text));
    }

    /** Hear an example sentence (or the word itself in a deck without them) and choose its meaning; adds to {@code used}. */
    private List<Asked> listening(List<VocabularyDeckService.Card> cards, Set<String> used, int count) {
        record Heard(VocabularyDeckService.Card card, String speech, String meaning, boolean sentence) {}
        List<Heard> pool = new ArrayList<>();
        for (var card : cards) {
            boolean sentence = !clean(card.exampleJapanese()).isEmpty() && !clean(card.exampleVietnamese()).isEmpty();
            String speech = sentence ? clean(card.exampleJapanese())
                    : clean((clean(card.reading()).isEmpty() ? clean(card.word()) : card.reading()).replaceAll("［.*?］", ""));
            String meaning = clean(sentence ? card.exampleVietnamese() : card.meaning());
            if (!speech.isEmpty() && !meaning.isEmpty() && !speech.contains("〜")) pool.add(new Heard(card, speech, meaning, sentence));
        }
        Collections.shuffle(pool, random);
        List<Asked> questions = new ArrayList<>();
        for (var heard : pool) {
            if (questions.size() == count) break;
            if (used.contains(String.valueOf(heard.card().number()))) continue;
            // Words that sound the same would also be right.
            List<String> options = new ArrayList<>(pool.stream()
                    .filter(other -> !plain(other.speech()).equals(plain(heard.speech())) && !other.meaning().equals(heard.meaning()))
                    .sorted(Comparator.comparing((Heard other) -> other.card().unit() != heard.card().unit()))
                    .map(Heard::meaning).distinct().limit(3).toList());
            if (options.size() < 3) continue;
            options.add(heard.meaning());
            Collections.shuffle(options, random);
            used.add(String.valueOf(heard.card().number()));
            questions.add(new Asked(new PlayQuestion(String.valueOf(heard.card().number()), LISTENING, "",
                    heard.sentence() ? "Nghe câu rồi chọn nghĩa đúng." : "Nghe từ rồi chọn nghĩa đúng.", "ja", "vi", options,
                    heard.meaning(), heard.sentence() || clean(heard.card().word()).equals(heard.speech()) ? "" : clean(heard.card().word())), heard.speech()));
        }
        return questions;
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    private static String plain(String text) {
        return text.replaceAll("[\\s。、！？!?・]", "");
    }
}
