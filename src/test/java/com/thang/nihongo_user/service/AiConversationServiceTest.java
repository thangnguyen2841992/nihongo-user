package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.model.AiConversation;
import com.thang.nihongo_user.model.AiConversationTurn;
import com.thang.nihongo_user.repository.AiConversationRepository;
import com.thang.nihongo_user.repository.AiConversationTurnRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiConversationServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final VocabularyDeckService decks = mock(VocabularyDeckService.class);
    private final GrammarQuizService grammar = mock(GrammarQuizService.class);
    private final AiConversationRepository conversations = mock(AiConversationRepository.class);
    private final AiConversationTurnRepository turns = mock(AiConversationTurnRepository.class);
    private final GeminiJsonClient gemini = mock(GeminiJsonClient.class);
    private final AiConversationService service =
            new AiConversationService(decks, grammar, conversations, turns, gemini, mapper);
    private final Map<String, AiConversation> stored = new HashMap<>();
    private final List<AiConversationTurn> lines = new ArrayList<>();
    private final ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);

    private JsonNode node(String text) throws Exception {
        return mapper.readTree(text);
    }

    @BeforeEach void setUp() {
        // 2026-12-04 10:00 in Vietnam, server clock in UTC.
        service.clock = Clock.fixed(Instant.parse("2026-12-04T03:00:00Z"), ZoneOffset.UTC);
        var deck = new VocabularyDeckService.Deck("minna-2", "Minna II", "N4", 2, List.of(
                new VocabularyDeckService.Card(1, 26, "見ます", "みます", "xem", "", "", ""),
                new VocabularyDeckService.Card(2, 27, "飼います", "かいます", "nuôi", "", "", "")));
        when(decks.get("u1", 9L)).thenReturn(deck);
        var bank = new GrammarQuizService.Bank("n4", "N4", "N4", 1,
                List.of(new GrammarQuizService.Lesson(26, "Bài 26"), new GrammarQuizService.Lesson(27, "Bài 27")),
                List.of(new GrammarQuizService.Question("q1", 26, "～んです", "USAGE", "", "", "", List.of(), "", List.of())));
        when(grammar.bankForLevel("N4")).thenReturn(bank);
        when(conversations.save(any())).thenAnswer(call -> {
            AiConversation c = call.getArgument(0);
            stored.put(c.getId(), c);
            return c;
        });
        when(conversations.findByIdAndUserId(anyString(), anyString())).thenAnswer(call ->
                Optional.ofNullable(stored.get((String) call.getArgument(0)))
                        .filter(c -> c.getUserId().equals(call.getArgument(1))));
        when(turns.save(any())).thenAnswer(call -> {
            lines.add(call.getArgument(0));
            return call.getArgument(0);
        });
        when(turns.findByConversationIdOrderBySeqAsc(anyString())).thenAnswer(call -> lines.stream()
                .filter(t -> t.getConversationId().equals(call.getArgument(0)))
                .sorted(Comparator.comparingInt(AiConversationTurn::getSeq)).toList());
        when(turns.countByUserIdAndRoleAndCreatedAtGreaterThanEqual(anyString(), anyString(), any())).thenAnswer(call ->
                lines.stream().filter(t -> t.getUserId().equals(call.getArgument(0)) && t.getRole().equals(call.getArgument(1))).count());
    }

    private AiConversationService.Session started() throws Exception {
        when(gemini.generate(prompts.capture(), any(), anyDouble()))
                .thenReturn(node("{\"reply\":\"すみません、何かお困りですか。\",\"replyTranslation\":\"Xin lỗi, bạn cần giúp gì không?\"}"));
        return service.start("u1", 9L, new AiConversationService.Start("ASK_WAY", 26));
    }

    @Test void startsWithTheAiOpeningLineAndTheFocusLesson() throws Exception {
        var session = started();
        assertEquals("ACTIVE", session.status());
        assertEquals("Hỏi đường", session.title());
        assertEquals("Bài 26", session.unitName());
        assertEquals(1, session.turns().size());
        assertEquals("AI", session.turns().get(0).role());
        assertEquals("Xin lỗi, bạn cần giúp gì không?", session.turns().get(0).translation());
        String prompt = prompts.getValue();
        assertTrue(prompt.contains("～んです"), "grammar of the focus lesson goes into the prompt");
        assertTrue(prompt.contains("見ます（みます）"), "N4 words of the same lesson go into the prompt");
        assertFalse(prompt.contains("飼います"), "words of other lessons stay out");
    }

    /** The conversation with the third beast of N3, whose chapter teaches four patterns here; lesson 7 is another chapter. */
    private AiConversationService.Session duel() throws Exception {
        var pairs = List.of(new GrammarQuizService.Pair("〜させてもらう", "được phép làm"), new GrammarQuizService.Pair("〜がる", "tỏ ra"),
                new GrammarQuizService.Pair("〜たとたん", "vừa… thì"), new GrammarQuizService.Pair("〜出す", "bắt đầu"));
        when(grammar.bankForLevel("N3")).thenReturn(new GrammarQuizService.Bank("n3", "N3", "N3", 2, List.of(), List.of(
                new GrammarQuizService.Question("q5", 5, "", "MATCH", "", "", "", List.of(), "", pairs),
                new GrammarQuizService.Question("q7", 7, "", "MATCH", "", "", "", List.of(), "", List.of(new GrammarQuizService.Pair("〜ようとする", "định làm"))))));
        when(gemini.generate(prompts.capture(), any(), anyDouble())).thenReturn(node("{\"reply\":\"はい、農園です。\",\"replyTranslation\":\"Vâng, nông trại đây.\"}"));
        return service.startBeast("u1", 9L, 3);
    }
    private AiConversationService.Session say(String id, String text, boolean correct, String used) throws Exception {
        when(gemini.generate(prompts.capture(), any(), anyDouble())).thenReturn(node("{\"feedback\":{\"correct\":" + correct
                + ",\"corrected\":\"直\",\"explanation\":\"\",\"natural\":\"\"},\"reply\":\"そうですか。\",\"replyTranslation\":\"Vậy à.\",\"goalReached\":true,\"usedPatterns\":" + used + "}"));
        return service.send("u1", id, new AiConversationService.Message(text));
    }

    @Test void theBeastTalksAboutItsOwnChapterOnly() throws Exception {
        var session = duel();
        assertEquals(List.of("〜させてもらう", "〜がる", "〜たとたん", "〜出す"), session.duel().patterns().stream().map(AiConversationService.Pattern::pattern).toList());
        assertTrue(prompts.getValue().contains("1. 〜させてもらう") && prompts.getValue().contains("4. 〜出す"));
        assertFalse(prompts.getValue().contains("ようとする"), "patterns of other islands stay out");
        assertFalse(prompts.getValue().contains("見ます"), "so do the words of the course deck");
        assertNull(session.unitName(), "it is no practice of a single lesson");
    }

    @Test void theBeastFallsAfterEnoughCorrectLinesWithEnoughPatterns() throws Exception {
        String id = duel().id();
        assertFalse(say(id, "一つ目", true, "[1, 9, 0]").goalReached(), "what the AI says about the goal does not count");
        say(id, "二つ目", false, "[2, 3]");
        var half = say(id, "三つ目", true, "[1, 2]");
        assertEquals(List.of(2, 2), List.of(half.duel().correct(), half.duel().used()), "wrong lines and unknown numbers do not count");
        assertTrue(prompts.getValue().contains("1. 〜させてもらう (được phép làm) — already used"));
        half = say(id, "三つ目！", true, "[1]");
        assertEquals(2, half.duel().correct(), "the same line said again counts once");
        assertFalse(say(id, "四つ目", true, "[]").goalReached());
        assertFalse(say(id, "五つ目", true, "[]").goalReached(), "four lines, but only two patterns");
        var won = say(id, "六つ目", true, "[4]");
        assertTrue(won.goalReached());
        assertEquals(List.of(true, true, false, true), won.duel().patterns().stream().map(AiConversationService.Pattern::used).toList());
    }

    @Test void theBeastGoesOnWithItsUnfinishedConversation() throws Exception {
        var first = duel();
        when(conversations.findFirstByUserIdAndCourseIdAndScenarioAndStatusOrderByCreatedAtDesc("u1", 9L, "ISLE_3", "ACTIVE")).thenReturn(Optional.of(stored.get(first.id())));
        assertEquals(first.id(), service.startBeast("u1", 9L, 3).id());
        stored.get(first.id()).setLearnerTurns(AiConversationService.MAX_TURNS);
        assertNotEquals(first.id(), service.startBeast("u1", 9L, 3).id(), "nothing more can be said there");
    }

    @Test void theBeastsAreMetOnTheirIslandsOnly() {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.start("u1", 9L, new AiConversationService.Start("ISLE_3", null))).getStatusCode().value());
        assertTrue(AiConversationScenarios.ALL.stream().noneMatch(s -> s.id().startsWith("ISLE_")));
        assertNull(IslandBeasts.ofTalk("KONBINI").orElse(null));
    }

    @Test void rejectsAFocusLessonOutsideTheCourse() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.start("u1", 9L, new AiConversationService.Start("ASK_WAY", 99)));
        assertEquals(400, error.getStatusCode().value());
        verifyNoInteractions(gemini);
    }

    @Test void correctsTheLearnerLineAndAnswersInCharacter() throws Exception {
        var session = started();
        when(gemini.generate(prompts.capture(), any(), anyDouble())).thenReturn(node("""
                {"feedback":{"correct":false,"corrected":"駅はどこですか。","explanation":"Dùng です thay vì ます.","natural":""},
                 "reply":"まっすぐ行ってください。","replyTranslation":"Hãy đi thẳng.","goalReached":true}"""));
        var after = service.send("u1", session.id(), new AiConversationService.Message("  駅はどこますか  "));
        assertEquals(1, after.learnerTurns());
        assertTrue(after.goalReached());
        assertEquals(3, after.turns().size());
        var learner = after.turns().get(1);
        assertEquals("駅はどこますか", learner.text());
        assertFalse(learner.feedback().correct());
        assertEquals("駅はどこですか。", learner.feedback().corrected());
        assertEquals("まっすぐ行ってください。", after.turns().get(2).text());
        assertTrue(prompts.getValue().contains("<learner>駅はどこますか</learner>"));
        assertTrue(prompts.getValue().contains("YOU: すみません、何かお困りですか。"));
        assertEquals(1, after.usedToday());
    }

    @Test void stopsAtTheDailyLimit() throws Exception {
        var session = started();
        service.dailyTurns = 0;
        var error = assertThrows(ResponseStatusException.class,
                () -> service.send("u1", session.id(), new AiConversationService.Message("はい")));
        assertEquals(429, error.getStatusCode().value());
    }

    @Test void rejectsEmptyOrTooLongLines() throws Exception {
        var session = started();
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.send("u1", session.id(), new AiConversationService.Message("   "))).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.send("u1", session.id(), new AiConversationService.Message("あ".repeat(201)))).getStatusCode().value());
    }

    @Test void anotherLearnerCannotReadOrContinueTheConversation() throws Exception {
        var session = started();
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.send("u2", session.id(), new AiConversationService.Message("はい"))).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.get("u2", session.id())).getStatusCode().value());
    }

    @Test void invalidAiAnswerSavesNothing() throws Exception {
        var session = started();
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node("{\"feedback\":{},\"reply\":\"\"}"));
        assertEquals(502, assertThrows(ResponseStatusException.class,
                () -> service.send("u1", session.id(), new AiConversationService.Message("はい"))).getStatusCode().value());
        assertEquals(1, lines.size());
        assertEquals(0, stored.get(session.id()).getLearnerTurns());
    }

    @Test void hintsAreLimitedPerConversation() throws Exception {
        var session = started();
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node("""
                {"hints":[{"japanese":"駅はどこですか。","vietnamese":"Ga ở đâu?"},{"japanese":"","vietnamese":""}]}"""));
        for (int i = 0; i < AiConversationService.MAX_HINTS; i++) {
            var hints = service.hints("u1", session.id());
            assertEquals(1, hints.hints().size());
            assertEquals(AiConversationService.MAX_HINTS - i - 1, hints.hintsLeft());
        }
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.hints("u1", session.id())).getStatusCode().value());
    }

    @Test void finishWritesTheReviewOnceAndClosesTheConversation() throws Exception {
        var session = started();
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node("""
                {"feedback":{"correct":true,"corrected":"","explanation":"Tốt!","natural":""},
                 "reply":"はい。","replyTranslation":"Vâng.","goalReached":false}"""));
        service.send("u1", session.id(), new AiConversationService.Message("駅はどこですか。"));
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node("""
                {"overall":"Khá tốt.","strengths":["Lịch sự"],"mistakes":[],"goalReached":true,
                 "newWords":[{"word":"角","reading":"かど","meaning":"góc phố"},{"word":"角","reading":"かど","meaning":"góc"}]}"""));
        var done = service.finish("u1", session.id());
        assertEquals("FINISHED", done.status());
        assertTrue(done.summary().goalReached());
        assertEquals(1, done.summary().newWords().size(), "duplicate words are dropped");
        assertEquals("Khá tốt.", done.summary().overall());

        reset(gemini);
        assertEquals("Khá tốt.", service.finish("u1", session.id()).summary().overall());
        verifyNoInteractions(gemini);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.send("u1", session.id(), new AiConversationService.Message("はい"))).getStatusCode().value());
    }

    @Test void finishingWithoutAnyLineNeedsNoAi() throws Exception {
        var session = started();
        reset(gemini);
        var done = service.finish("u1", session.id());
        assertEquals("FINISHED", done.status());
        assertNull(done.summary());
        verifyNoInteractions(gemini);
    }

    @Test void onlyTheOwnerHearsTheAiLines() throws Exception {
        var session = started();
        assertEquals("すみません、何かお困りですか。", service.speechText("u1", session.id(), 1));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.speechText("u2", session.id(), 1)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.speechText("u1", session.id(), 2)).getStatusCode().value());
    }

    @Test void theFourthLineAboutALessonChecksTheLessonCompletion() throws Exception {
        var auto = mock(LessonAutoCompletion.class);
        service.setAutoCompletion(auto);
        var session = started();
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node("""
                {"feedback":{"correct":true,"corrected":"","explanation":"","natural":""},
                 "reply":"はい。","replyTranslation":"Vâng.","goalReached":false}"""));
        for (int line = 1; line < LessonAutoCompletion.CONVERSATION_LINES; line++)
            service.send("u1", session.id(), new AiConversationService.Message("はい"));
        verify(auto, never()).afterQuiz(any(), any(), anyInt());
        service.send("u1", session.id(), new AiConversationService.Message("はい"));
        verify(auto).afterQuiz("u1", 9L, 26);
    }

    @Test void todayStartsAtMidnightInVietnam() {
        // 2026-12-04 00:00 in Vietnam is 2026-12-03 17:00 UTC.
        assertEquals(LocalDateTime.of(2026, 12, 3, 17, 0), service.startOfToday());
    }

    @Test void mysteryQuestsKeepTheirSecretInThePromptOnly() {
        var quest = AiConversationScenarios.find("MYSTERY_CAKE").orElseThrow();
        assertTrue(quest.quest());
        assertTrue(AiConversationService.secretRules(quest).contains("Kenta"));
        assertFalse(quest.mission().contains("Kenta"), "the learner's mission must not give the answer away");
        var everyday = AiConversationScenarios.find("KONBINI").orElseThrow();
        assertFalse(everyday.quest());
        assertEquals("", AiConversationService.secretRules(everyday));
        assertEquals(3, AiConversationScenarios.ALL.stream().filter(AiConversationScenarios.Scenario::quest).count());
    }
}
