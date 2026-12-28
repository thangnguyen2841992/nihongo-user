package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.gamification.ShadowingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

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

    static final ExamQuestions.Mix FULL = new ExamQuestions.Mix(4, 2, 4, 3, 3, 4);

    private void check(List<ExamQuestions.Asked> list, String where) {
        assertEquals(20, list.size(), where);
        assertEquals(4, count(list, "GRAMMAR"));
        assertEquals(2, count(list, "READING") + count(list, "HAN_VIET"));
        assertEquals(3, count(list, "LISTENING"));
        assertEquals(3, count(list, "DICTATION"));
        assertEquals(4, count(list, "SHADOWING"));
        for (var asked : list) {
            var q = asked.question();
            boolean sentence = List.of("DICTATION", "SHADOWING").contains(q.kind());
            assertEquals(sentence || q.kind().equals("LISTENING"), asked.speech() != null);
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
        assertEquals(7, list.stream().filter(a -> a.question().options().isEmpty()).map(ExamQuestions.Asked::speech).distinct().count());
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
