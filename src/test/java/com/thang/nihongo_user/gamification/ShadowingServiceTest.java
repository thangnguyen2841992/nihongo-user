package com.thang.nihongo_user.gamification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thang.nihongo_user.service.GrammarQuizService;
import com.thang.nihongo_user.service.JapaneseReadingService;
import com.thang.nihongo_user.service.VocabularyDeckService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ShadowingServiceTest {
    private final VocabularyDeckService decks = mock(VocabularyDeckService.class);
    private final GrammarQuizService grammar = mock(GrammarQuizService.class);
    private final XpEventRepository events = mock(XpEventRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private ShadowingService service;

    @BeforeEach void setUp() throws Exception {
        service = new ShadowingService(decks, grammar, new JapaneseReadingService(new ObjectMapper()), events, publisher);
        when(decks.get("u", 3L)).thenReturn(new VocabularyDeckService.Deck("d", "N3", "N3", 1, List.of(
                new VocabularyDeckService.Card(1, 1, "雨", "あめ", "mưa", "VŨ", "毎日 日本語を 勉強します。", "Mỗi ngày tôi học tiếng Nhật."))));
        when(grammar.bank("u", 3L)).thenReturn(new GrammarQuizService.Bank("g", "N3", "N3", 3, List.of(), List.of(
                new GrammarQuizService.Question("1-1", 2, "〜始める", "FORM", "?", "先月から ピアノを ＿＿ 始めました。", "習い",
                        List.of("習い", "習う", "習って", "習った"), "", null),
                new GrammarQuizService.Question("1-2", 2, "〜始める", "USAGE", "?", "雨が 降り始めました。", "Bắt đầu",
                        List.of(), "", null),
                new GrammarQuizService.Question("1-3", 2, "x", "MATCH", "?", "", "", List.of(), "", null))));
    }

    @Test void linesComeFromExamplesAndFilledGrammarSentences() {
        var lines = service.lines("u", 3L).lines();
        assertEquals(List.of("ex-1", "gr-1-1", "gr-1-2"), lines.stream().map(ShadowingService.Line::ref).toList());
        assertEquals("先月から ピアノを 習い 始めました。", lines.get(1).japanese());
    }

    @Test void kanaComparisonAcceptsTheSameSoundsWrittenDifferently() {
        var graded = service.grade("u", 3L, new ShadowingService.Attempt("ex-1", "まいにち にほんごを べんきょうします"));
        assertEquals(100, graded.score());
        assertTrue(graded.passed());
        assertEquals(ShadowingService.LINE_XP, graded.xp());
        verify(publisher).publishEvent(any(GameEvents.XpEarned.class));
    }

    @Test void poorAttemptsAndTheDailyCapEarnNothing() {
        var poor = service.grade("u", 3L, new ShadowingService.Attempt("ex-1", "こんにちは"));
        assertFalse(poor.passed());
        assertEquals(0, poor.xp());
        when(events.countKindOn(eq("u"), eq(XpKind.SHADOWING), any())).thenReturn((long) ShadowingService.DAILY_XP_LINES);
        assertEquals(0, service.grade("u", 3L, new ShadowingService.Attempt("ex-1", "毎日日本語を勉強します")).xp());
        verify(publisher, never()).publishEvent(any(GameEvents.XpEarned.class));
    }

    @Test void unknownLinesAreRejected() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.grade("u", 3L, new ShadowingService.Attempt("ex-999", "あ")));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test void dictationIsGradedBySoundAndRevealsTheSentence() {
        var right = service.dictation("u", 3L, new ShadowingService.Dictation("ex-1", "まいにちにほんごをべんきょうします"));
        assertTrue(right.passed());
        assertEquals("毎日 日本語を 勉強します。", right.japanese());
        assertEquals(ShadowingService.DICTATION_XP, right.xp());
        var wrong = service.dictation("u", 3L, new ShadowingService.Dictation("ex-1", "まいにち"));
        assertFalse(wrong.passed());
        assertEquals(0, wrong.xp());
    }

    @Test void scoreIsRelativeEditDistance() {
        assertEquals(100, ShadowingService.score("あめ", "あめ"));
        assertEquals(50, ShadowingService.score("あめ", "あさ"));
        assertEquals(0, ShadowingService.score("あめ", ""));
    }
}
