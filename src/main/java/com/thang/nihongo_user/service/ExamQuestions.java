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
 * Written and heard questions of a JLPT level for the cultivation tests, whatever courses the learner owns: the textbook decks and
 * grammar banks of N4 and N3, and a set written for N5, which has no textbook deck. The beasts of the N3 islands ask about one
 * chapter of the textbook only ({@link #pickIsland}).
 */
@Service
public class ExamQuestions {
    /** The N5 set: used in tests only, never offered as a course's flashcards or grammar quiz. */
    record Entrance(String id, String title, String level, List<VocabularyDeckService.Card> cards,
                    List<GrammarQuizService.Lesson> lessons, List<GrammarQuizService.Question> questions) {}
    /** How many questions of each kind. The {@link Asked#speech} of the {@code heard} ones is played, never shown. */
    public record Mix(int vocabulary, int kanji, int grammar, int heard) {
        public int total() { return vocabulary + kanji + grammar + heard; }
    }
    /** A sentence to hear, then to type or say again. */
    public static final String HEARD = "HEARD";
    /** {@code speech}: the Japanese to play for a {@link #HEARD} question; null for a written one. */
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
    /** Words of each chapter of TRY! N3, whose lessons the N3 deck does not follow; {@code unit} is the chapter. */
    private final List<VocabularyDeckService.Card> islandWords;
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
        try (var input = new ClassPathResource("content/try-n3-island-words.json").getInputStream()) {
            islandWords = List.of(mapper.readValue(input, VocabularyDeckService.Card[].class));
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

    /** Questions about the chapter of an island's beast, in random order; their wrong options come from it too. */
    public List<Asked> pickIsland(int beast, Mix mix) {
        var chapter = IslandBeasts.number(beast).orElseThrow();
        return pick("beast " + beast, new Source(islandWords(beast),
                source(chapter.level()).grammar().stream().filter(q -> chapter.teaches(q.unit())).toList()), mix);
    }

    /** The words of a beast's chapter. */
    List<VocabularyDeckService.Card> islandWords(int beast) {
        var chapter = IslandBeasts.number(beast).orElseThrow();
        return chapter.level().equals("N3") ? islandWords.stream().filter(card -> card.unit() == beast).toList()
                : source(chapter.level()).cards().stream().filter(card -> chapter.teaches(card.unit())).toList();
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
        questions.addAll(spoken.subList(0, Math.min(spoken.size(), mix.heard())));
        if (questions.size() != mix.total()) throw new IllegalStateException("Not enough exam questions for " + level);
        Collections.shuffle(questions, random);
        return questions;
    }

    private static void addSentence(Map<String, Asked> sentences, String ref, String sentence, String note) {
        String text = clean(sentence);
        int length = plain(text).length();
        if (length < SHORTEST || length > LONGEST || UNFIT.matcher(text).find()) return;
        sentences.putIfAbsent(plain(text), new Asked(new PlayQuestion(ref, HEARD, "", "Nghe rồi gõ hoặc nói lại cả câu.",
                "ja", "ja", List.of(), text, clean(note)), text));
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    private static String plain(String text) {
        return text.replaceAll("[\\s。、！？!?・]", "");
    }
}
