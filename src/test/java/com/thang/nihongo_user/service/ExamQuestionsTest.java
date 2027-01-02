package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.gamification.ShadowingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ExamQuestionsTest {
    VocabularyDeckService decks;
    ExamQuestions exam;
    GrammarQuizService grammar;

    @BeforeEach void content() throws Exception {
        var mapper = new ObjectMapper();
        decks = new VocabularyDeckService(null, null, null, mapper);
        grammar = new GrammarQuizService(decks, null, mapper);
        exam = new ExamQuestions(decks, grammar, mapper);
    }

    static final ExamQuestions.Mix FULL = new ExamQuestions.Mix(4, 2, 4, 10);

    private void check(List<ExamQuestions.Asked> list, String where) {
        assertEquals(20, list.size(), where);
        assertEquals(4, count(list, "GRAMMAR"));
        assertEquals(2, count(list, "READING") + count(list, "HAN_VIET"));
        assertEquals(10, count(list, "HEARD"));
        for (var asked : list) {
            var q = asked.question();
            boolean sentence = q.kind().equals("HEARD");
            assertEquals(sentence, asked.speech() != null);
            if (asked.speech() != null) assertEquals("", q.prompt(), "the learner must listen");
            if (sentence) {
                assertEquals(asked.speech(), q.answer());
                assertTrue(q.options().isEmpty());
                assertFalse(asked.speech().matches(".*[0-9A-Za-z「＿：〜].*"), asked.speech());
            } else {
                assertTrue(q.options().size() == 4 && new HashSet<>(q.options()).size() == 4 && q.options().contains(q.answer()), where + " " + q);
            }
        }
        assertEquals(20, list.stream().map(a -> a.question().kind().equals("GRAMMAR") ? "gr-" + a.question().ref() : a.question().ref()).distinct().count(),
                "nothing is asked twice");
        assertEquals(10, list.stream().filter(a -> a.question().options().isEmpty()).map(ExamQuestions.Asked::speech).distinct().count());
    }
    private static long count(List<ExamQuestions.Asked> list, String kind) {
        return list.stream().filter(a -> a.question().kind().equals(kind)).count();
    }

    @Test void eachLevelGivesTheRequestedMix() {
        for (String level : List.of("N5", "N4", "N3")) for (int round = 0; round < 60; round++) check(exam.pick(level, FULL), level);
    }

    @Test void stageTestsAskOnlyAboutTheirLessons() {
        for (int round = 0; round < 60; round++) {
            units(exam.pickStage("N4", 2, FULL), "N4", 26, 34, 26, 34);
            units(exam.pickStage("N4", 3, FULL), "N4", 35, 42, 35, 42);
            units(exam.pickStage("N3", 2, FULL), "N3", 1, 4, 1, 7);
            units(exam.pickStage("N3", 3, FULL), "N3", 5, 8, 8, 14);
        }
        assertEquals("Bài 26–34", exam.lessons("N4", 2));
        assertTrue(exam.hasStages("N4") && exam.hasStages("N3"));
        assertFalse(exam.hasStages("N5") || exam.hasStages("N2"));
    }
    private void units(List<ExamQuestions.Asked> list, String level, int from, int to, int grammarFrom, int grammarTo) {
        check(list, level + " " + from);
        var words = new java.util.HashMap<String, Integer>();
        decks.deckForLevel(level).cards().forEach(card -> words.put(String.valueOf(card.number()), card.unit()));
        var bank = new java.util.HashMap<String, Integer>();
        grammar.bankForLevel(level).questions().forEach(q -> bank.put(q.id(), q.unit()));
        for (var asked : list) {
            String ref = asked.question().ref();
            boolean isGrammar = asked.question().kind().equals("GRAMMAR") || ref.startsWith("gr-");
            int unit = isGrammar ? bank.get(ref.replaceFirst("^gr-", "")) : words.get(ref.replaceFirst("^ex-", ""));
            assertTrue(isGrammar ? unit >= grammarFrom && unit <= grammarTo : unit >= from && unit <= to, level + " " + asked);
        }
    }

    private static String plain(String japanese) { return japanese.replaceAll("[\\s。、！？!?]", ""); }

    /** The words of an island are words its learner has met in the lessons of that island. */
    @Test void theWordsOfABeastComeFromItsLessons() {
        var bank = grammar.bankForLevel("N3").questions();
        for (var beast : IslandBeasts.of("N3")) {
            String lessons = bank.stream().filter(q -> beast.teaches(q.unit()) && q.sentence() != null)
                    .map(q -> plain(q.sentence().replace("＿＿", q.answer()))).collect(java.util.stream.Collectors.joining("|"));
            var words = exam.islandWords(beast.number());
            assertTrue(words.size() >= 12, beast.name());
            assertEquals(words.size(), words.stream().map(VocabularyDeckService.Card::meaning).distinct().count());
            for (var card : words) {
                String stem = card.word().matches(".*[一-龯].*") ? card.word().replaceAll("[ぁ-ん]+$", "") : card.word();
                assertTrue(lessons.contains(stem), beast.name() + " " + card.word());
            }
        }
    }

    /** A stop of N4 is some lessons of Minna no Nihongo II, every lesson on one stop, with patterns enough for the conversation. */
    @Test void theStopsOfN4CoverItsLessons() {
        var bank = grammar.bankForLevel("N4");
        assertEquals(12, IslandBeasts.of("N4").size());
        for (var lesson : bank.lessons()) assertEquals(1, IslandBeasts.of("N4").stream().filter(b -> b.teaches(lesson.unit())).count(), lesson.name());
        for (var beast : IslandBeasts.of("N4")) {
            assertTrue(bank.questions().stream().filter(q -> beast.teaches(q.unit()) && q.pairs() != null).mapToInt(q -> q.pairs().size()).sum() > IslandBeasts.TALK_PATTERNS, beast.name());
            assertTrue(exam.islandWords(beast.number()).stream().allMatch(card -> beast.teaches(card.unit())));
        }
        assertEquals(IslandBeasts.ALL.size(), IslandBeasts.ALL.stream().map(b -> b.talk().id()).distinct().count());
        assertEquals(IslandBeasts.ALL.size(), IslandBeasts.ALL.stream().map(IslandBeasts.Beast::name).distinct().count());
    }

    @Test void aBeastAsksOnlyAboutItsOwnChapter() {
        var bank = new java.util.HashMap<String, GrammarQuizService.Question>();
        for (String level : List.of("N4", "N3")) grammar.bankForLevel(level).questions().forEach(q -> bank.put(q.id(), q));
        var mix = new ExamQuestions.Mix(3, 2, 5, 5);
        for (var beast : IslandBeasts.ALL) for (int round = 0; round < 40; round++) {
            var list = exam.pickIsland(beast.number(), mix);
            assertEquals(15, list.size(), beast.name());
            assertEquals(5, count(list, "GRAMMAR"));
            assertEquals(5, count(list, "HEARD"));
            var words = exam.islandWords(beast.number());
            Set<String> numbers = new HashSet<>(), texts = new HashSet<>();
            for (var card : words) { numbers.add(String.valueOf(card.number())); texts.addAll(List.of(card.word(), card.reading(), card.meaning())); }
            for (var asked : list) {
                var q = asked.question();
                if (q.ref().startsWith("ex-")) assertTrue(numbers.contains(q.ref().substring(3)), beast.name() + " " + q);
                else if (q.kind().equals("GRAMMAR") || q.kind().equals("HEARD"))
                    assertTrue(beast.teaches(bank.get(q.ref().replaceFirst("^gr-", "")).unit()), beast.name() + " " + q);
                else {
                    assertTrue(numbers.contains(q.ref()), beast.name() + " " + q);
                    assertTrue(q.options().size() == 4 && new HashSet<>(q.options()).size() == 4 && q.options().contains(q.answer()), q.toString());
                    if (q.kind().equals("MEANING") || q.kind().equals("WORD")) assertTrue(texts.containsAll(q.options()), "wrong options are from the island too: " + q);
                }
            }
        }
    }

    /** What is heard must be gradable: a perfect answer, in kanji or in kana only, passes. */
    @Test void everySentenceCanBePassed() throws Exception {
        var readings = new JapaneseReadingService(new ObjectMapper());
        for (String level : List.of("N5", "N4", "N3")) for (int round = 0; round < 40; round++)
            for (var asked : exam.pick(level, FULL)) if (asked.question().options().isEmpty()) {
                String kana = readings.kanaReading(asked.speech());
                for (String said : List.of(asked.speech().replaceAll("[ 　。、？！]", ""), kana))
                    assertTrue(ShadowingService.score(kana, readings.kanaReading(said)) >= 80, asked.speech() + " | " + kana + " | " + readings.kanaReading(said));
            }
    }

    @Test void levelsWithoutContentAreNotAvailable() {
        assertTrue(exam.available("N5") && exam.available("N4") && exam.available("N3"));
        assertFalse(exam.available("N2"));
        assertFalse(exam.available("N1"));
    }

    @Test void n5WordsAreOnlyForExams() {
        assertNull(decks.deckForLevel("N5"));
        assertEquals("N4", decks.deckForLevel("N4").level());
        assertEquals("N3", decks.deckForLevel("N3").level());
    }
}
