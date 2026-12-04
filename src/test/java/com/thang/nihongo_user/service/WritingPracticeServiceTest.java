package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.model.WritingSubmission;
import com.thang.nihongo_user.repository.WritingSubmissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WritingPracticeServiceTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final VocabularyDeckService decks = mock(VocabularyDeckService.class);
    private final GrammarQuizService grammar = mock(GrammarQuizService.class);
    private final WritingSubmissionRepository submissions = mock(WritingSubmissionRepository.class);
    private final GeminiJsonClient gemini = mock(GeminiJsonClient.class);
    private final WritingPracticeService service = new WritingPracticeService(decks, grammar, submissions, gemini, mapper);
    private final Map<String, WritingSubmission> stored = new LinkedHashMap<>();
    private final ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);

    private static final String ESSAY = "週末、友達と映画を見ました。とても楽しいでした。";
    private static final String REVIEW = """
            {"sentences":[
               {"original":"週末、友達と映画を見ました。","correct":true,"corrected":"週末、友達と映画を見ました。","explanation":""},
               {"original":"とても楽しいでした。","correct":false,"corrected":"とても楽しかったです。","explanation":"Tính từ い chia quá khứ là ～かったです."}],
             "scores":{"grammar":6,"vocabulary":7,"naturalness":7,"task":12},
             "patternUse":[{"pattern":"～んです","used":false,"comment":"Chưa dùng."},{"pattern":"lạ","used":true,"comment":""}],
             "overall":"Bài khá tốt.","strengths":["Câu ngắn gọn"],
             "improvedVersion":"週末、友達と映画を見ました。とても楽しかったです。",
             "modelAnswer":"先週の土曜日、友達と映画を見に行きました。","modelTranslation":"Thứ bảy tuần trước…",
             "newWords":[{"word":"映画館","reading":"えいがかん","meaning":"rạp chiếu phim"},{"word":"映画館","reading":"","meaning":"x"}]}""";

    @BeforeEach void setUp() {
        service.clock = Clock.fixed(Instant.parse("2026-12-04T03:00:00Z"), ZoneOffset.UTC);
        when(decks.get("u1", 9L)).thenReturn(new VocabularyDeckService.Deck("minna-2", "Minna II", "N4", 0, List.of()));
        when(grammar.bankForLevel("N4")).thenReturn(new GrammarQuizService.Bank("n4", "N4", "N4", 2,
                List.of(new GrammarQuizService.Lesson(26, "Bài 26")),
                List.of(new GrammarQuizService.Question("q1", 26, "～んです", "USAGE", "", "", "", List.of(), "", List.of()),
                        new GrammarQuizService.Question("q2", 26, "～ていただけませんか", "USAGE", "", "", "", List.of(), "", List.of()))));
        when(submissions.save(any())).thenAnswer(call -> {
            WritingSubmission s = call.getArgument(0);
            stored.put(s.getId(), s);
            return s;
        });
        when(submissions.findByIdAndUserId(anyString(), anyString())).thenAnswer(call ->
                Optional.ofNullable(stored.get((String) call.getArgument(0))).filter(s -> s.getUserId().equals(call.getArgument(1))));
        when(submissions.countByUserIdAndCreatedAtGreaterThanEqual(anyString(), any())).thenAnswer(call ->
                stored.values().stream().filter(s -> s.getUserId().equals(call.getArgument(0))).count());
    }

    private JsonNode node(String text) throws Exception {
        return mapper.readTree(text);
    }

    private WritingPracticeService.Submission submit() throws Exception {
        when(gemini.generate(prompts.capture(), any(), anyDouble())).thenReturn(node(REVIEW));
        return service.submit("u1", 9L, new WritingPracticeService.Submit("WEEKEND", null, 26, List.of("～んです"), "  " + ESSAY + " "));
    }

    @Test void optionsListTheLessonsWithTheirGrammar() {
        var options = service.options("u1", 9L);
        assertEquals("N4", options.level());
        assertEquals(List.of("～んです", "～ていただけませんか"), options.units().get(0).patterns());
        assertFalse(options.topics().isEmpty());
    }

    @Test void correctsEachSentenceAndScoresTheComposition() throws Exception {
        var result = submit();
        var review = result.review();
        assertEquals(ESSAY, result.text());
        assertEquals("Cuối tuần của tôi", result.topicTitle());
        assertEquals(2, review.sentences().size());
        assertTrue(review.sentences().get(0).correct());
        assertEquals("とても楽しかったです。", review.sentences().get(1).corrected());
        assertEquals(10, review.scores().task(), "scores are capped at 10");
        assertEquals(75, result.score(), "(6+7+7+10) × 2.5");
        assertEquals(List.of(new WritingPracticeService.PatternUse("～んです", false, "Chưa dùng.")), review.patternUse(),
                "only the required patterns are kept");
        assertEquals(1, review.newWords().size(), "duplicate words are dropped");
        assertEquals(1, result.usedToday());
        String prompt = prompts.getValue();
        assertTrue(prompt.contains("<essay>" + ESSAY + "</essay>"));
        assertTrue(prompt.contains("～んです"));
        assertTrue(prompt.contains("JLPT N4"));
    }

    @Test void theOwnerCanReadItAgainAndHearTheModelAnswer() throws Exception {
        var result = submit();
        assertEquals(75, service.get("u1", result.id()).score());
        assertEquals("先週の土曜日、友達と映画を見に行きました。", service.speechText("u1", result.id(), "model"));
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.get("u2", result.id())).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.speechText("u1", result.id(), "essay")).getStatusCode().value());
    }

    @Test void customTopicsAreFencedOffInThePrompt() throws Exception {
        when(gemini.generate(prompts.capture(), any(), anyDouble())).thenReturn(node(REVIEW));
        var result = service.submit("u1", 9L, new WritingPracticeService.Submit("CUSTOM", "Mùa đông ở Hà Nội", null, null, ESSAY));
        assertEquals("Mùa đông ở Hà Nội", result.topicTitle());
        assertTrue(prompts.getValue().contains("<topic>Mùa đông ở Hà Nội</topic>"));
        assertTrue(result.review().patternUse().isEmpty());
    }

    @Test void rejectsBadRequestsWithoutCallingTheAi() {
        for (var request : List.of(
                new WritingPracticeService.Submit("NOPE", null, null, null, ESSAY),
                new WritingPracticeService.Submit("CUSTOM", " ", null, null, ESSAY),
                new WritingPracticeService.Submit("WEEKEND", null, 26, List.of("～ばかり"), ESSAY),
                new WritingPracticeService.Submit("WEEKEND", null, null, List.of("～んです"), ESSAY),
                new WritingPracticeService.Submit("WEEKEND", null, 99, null, ESSAY),
                new WritingPracticeService.Submit("WEEKEND", null, null, null, "はい"),
                new WritingPracticeService.Submit("WEEKEND", null, null, null, "あ".repeat(601)))) {
            assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.submit("u1", 9L, request))
                    .getStatusCode().value(), request.toString());
        }
        verifyNoInteractions(gemini);
    }

    @Test void aPassingCompositionAboutALessonChecksTheLessonCompletion() throws Exception {
        var auto = mock(LessonAutoCompletion.class);
        service.setAutoCompletion(auto);
        submit(); // 75/100 about lesson 26
        verify(auto).afterQuiz("u1", 9L, 26);

        reset(auto);
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node(REVIEW.replace("\"grammar\":6", "\"grammar\":0")
                .replace("\"vocabulary\":7", "\"vocabulary\":0").replace("\"naturalness\":7", "\"naturalness\":0")));
        var low = service.submit("u1", 9L, new WritingPracticeService.Submit("WEEKEND", null, 26, List.of(), ESSAY));
        assertEquals(25, low.score());
        verify(auto, never()).afterQuiz(any(), any(), anyInt());
    }

    @Test void stopsAtTheDailyLimit() throws Exception {
        service.dailySubmissions = 1;
        submit();
        assertEquals(429, assertThrows(ResponseStatusException.class, () -> service.submit("u1", 9L,
                new WritingPracticeService.Submit("WEEKEND", null, null, null, ESSAY))).getStatusCode().value());
    }

    @Test void anAnswerWithoutSentencesIsInvalidAndNothingIsSaved() throws Exception {
        when(gemini.generate(anyString(), any(), anyDouble())).thenReturn(node("{\"sentences\":[],\"overall\":\"x\",\"improvedVersion\":\"x\"}"));
        assertEquals(502, assertThrows(ResponseStatusException.class, () -> service.submit("u1", 9L,
                new WritingPracticeService.Submit("WEEKEND", null, null, null, ESSAY))).getStatusCode().value());
        assertTrue(stored.isEmpty());
    }
}
