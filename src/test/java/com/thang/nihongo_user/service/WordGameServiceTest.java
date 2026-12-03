package com.thang.nihongo_user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nihongo.security.InternalCredentials;
import com.thang.nihongo_user.model.WordGameAttempt;
import com.thang.nihongo_user.model.WordGameSession;
import com.thang.nihongo_user.repository.LearnerNameClient;
import com.thang.nihongo_user.repository.WordGameAttemptRepository;
import com.thang.nihongo_user.repository.WordGameSessionRepository;
import com.thang.nihongo_user.service.WordGameService.Choice;
import com.thang.nihongo_user.service.WordGameService.Mode;
import com.thang.nihongo_user.service.WordGameService.Start;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WordGameServiceTest {
    /** A clock the test moves forward by hand. */
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-03T01:00:00Z"); // Thursday 08:00 in Vietnam
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(long ms) { now = now.plusMillis(ms); }
    }

    private final VocabularyDeckService decks = mock(VocabularyDeckService.class);
    private final GrammarQuizService grammar = mock(GrammarQuizService.class);
    private final WordGameAttemptRepository attempts = mock(WordGameAttemptRepository.class);
    private final WordGameSessionRepository sessions = mock(WordGameSessionRepository.class);
    private final LearnerNameClient names = mock(LearnerNameClient.class);
    private final InternalCredentials internal = mock(InternalCredentials.class);
    private final WordGameService service = new WordGameService(decks, grammar, attempts, sessions, names, internal, new ObjectMapper());
    private final TestClock clock = new TestClock();
    private final Map<String, WordGameSession> stored = new HashMap<>();

    private static VocabularyDeckService.Card card(int number, String word, String reading, String meaning, String hanViet) {
        return new VocabularyDeckService.Card(number, 26, word, reading, meaning, hanViet, "", "");
    }

    @BeforeEach void setUp() {
        service.clock = clock;
        service.random = new Random(7);
        when(decks.get("owner", 42L)).thenReturn(new VocabularyDeckService.Deck("minna", "Minna II", "N4", 6, List.of(
                card(1, "運動会", "うんどうかい", "hội thao", "VẬN ĐỘNG HỘI"),
                card(2, "いつでも", "", "bất cứ lúc nào", ""),
                card(3, "飼います", "かいます", "nuôi", "TỰ"),
                card(4, "食べます", "たべます", "ăn", "THỰC"),
                card(5, "飲みます", "のみます", "uống", "ẨM"),
                card(6, "寝ます", "ねます", "ngủ", "TẨM"))));
        when(grammar.bank("owner", 42L)).thenReturn(new GrammarQuizService.Bank("minna-grammar", "Minna II", "N4", 2, List.of(),
                List.of(new GrammarQuizService.Question("26-01", 26, "〜んです", "USAGE", "Dùng để làm gì?", "どうして 遅れたんですか。",
                                "Hỏi lý do", List.of("Hỏi lý do", "Ra lệnh", "Rủ rê", "Xin phép"), "Giải thích", null),
                        new GrammarQuizService.Question("26-09", 26, "〜んです", "MATCH", "?", "", "a\nb", List.of("a", "b"), "", List.of()))));
        when(sessions.save(any())).thenAnswer(invocation -> {
            WordGameSession session = invocation.getArgument(0);
            stored.put(session.getId(), session);
            return session;
        });
        when(sessions.lockById(anyString())).thenAnswer(invocation -> Optional.ofNullable(stored.get(invocation.<String>getArgument(0))));
        when(attempts.bestScore(any(), any(), any())).thenReturn(-1);
        when(attempts.save(any())).thenAnswer(invocation -> {
            WordGameAttempt attempt = invocation.getArgument(0);
            attempt.setId(7L);
            return attempt;
        });
    }

    /** The answer of the current question, read from the stored round (the browser never gets it). */
    private String answerOf(String sessionId, int index) throws Exception {
        var node = new ObjectMapper().readTree(stored.get(sessionId).getQuestions());
        return node.get(index).get("answer").asText();
    }

    @Test void theServerTimesEachAnswerAndNeverSendsTheAnswerBeforehand() throws Exception {
        var round = service.start("owner", 42L, new Start(Mode.VOCABULARY, null));
        assertEquals(6, round.total());
        assertEquals(5000, round.timeLimitMs());

        var first = service.next("owner", 42L, round.sessionId());
        assertEquals(0, first.index());
        assertEquals(4, first.options().size());
        String right = answerOf(round.sessionId(), 0);
        assertTrue(first.options().contains(right));

        clock.advance(300); // all within the network allowance: counts as instant
        var a1 = service.answer("owner", 42L, round.sessionId(), new Choice(0, right));
        assertTrue(a1.correct());
        assertEquals(100, a1.points());

        service.next("owner", 42L, round.sessionId());
        clock.advance(2800); // 2500 ms counted
        var a2 = service.answer("owner", 42L, round.sessionId(), new Choice(1, answerOf(round.sessionId(), 1)));
        assertEquals(75, a2.points());

        var third = service.next("owner", 42L, round.sessionId());
        clock.advance(1000);
        assertSame(third.options(), third.options());
        assertEquals(third.index(), service.next("owner", 42L, round.sessionId()).index(), "asking again keeps the clock");
        clock.advance(4299); // 4999 ms counted, third in a row: 50 × 1.2
        var a3 = service.answer("owner", 42L, round.sessionId(), new Choice(2, answerOf(round.sessionId(), 2)));
        assertEquals(60, a3.points());
        assertEquals(3, a3.streak());

        service.next("owner", 42L, round.sessionId());
        clock.advance(6000); // too late, even with the right answer
        var a4 = service.answer("owner", 42L, round.sessionId(), new Choice(3, answerOf(round.sessionId(), 3)));
        assertTrue(a4.timedOut());
        assertEquals(0, a4.points());
        assertEquals(0, a4.streak());
        assertEquals(235, a4.score());
    }

    @Test void aRetriedAnswerReturnsTheSameGradeAndAnswersMustFollowTheRound() throws Exception {
        var round = service.start("owner", 42L, new Start(Mode.KANJI, null));
        assertThrows(ResponseStatusException.class, () -> service.answer("owner", 42L, round.sessionId(), new Choice(0, "x")),
                "a question must be sent before it is answered");
        service.next("owner", 42L, round.sessionId());
        var answered = service.answer("owner", 42L, round.sessionId(), new Choice(0, "sai"));
        var again = service.answer("owner", 42L, round.sessionId(), new Choice(0, answerOf(round.sessionId(), 0)));
        assertFalse(again.correct());
        assertEquals(answered.expected(), again.expected());
        assertThrows(ResponseStatusException.class, () -> service.answer("owner", 42L, round.sessionId(), new Choice(5, "x")));
        assertThrows(ResponseStatusException.class, () -> service.next("intruder", 42L, round.sessionId()));
        assertThrows(ResponseStatusException.class, () -> service.next("owner", 99L, round.sessionId()));
    }

    @Test void finishingARoundStoresTheAttemptAndReportsTheWeeklyRank() throws Exception {
        when(attempts.bestScoreSince(eq("owner"), eq(42L), eq(Mode.GRAMMAR), any())).thenReturn(100);
        when(attempts.playersAbove(eq(42L), eq(Mode.GRAMMAR), any(), eq(100))).thenReturn(List.of("someone"));
        var round = service.start("owner", 42L, new Start(Mode.GRAMMAR, null));
        assertEquals(1, round.total(), "MATCH questions are left out");
        assertEquals(10_000, round.timeLimitMs());
        service.next("owner", 42L, round.sessionId());
        clock.advance(5300);
        var last = service.answer("owner", 42L, round.sessionId(), new Choice(0, "Hỏi lý do"));
        assertTrue(last.finished());
        assertEquals(75, last.result().score());
        assertEquals(2, last.result().weeklyRank());
        assertEquals("〜んです · Giải thích", last.result().answers().get(0).note());
        verify(attempts).save(argThat(a -> a.getScore() == 75 && a.getMode() == Mode.GRAMMAR && "minna-grammar".equals(a.getContentId())));
        assertThrows(ResponseStatusException.class, () -> service.next("owner", 42L, round.sessionId()));
    }

    @Test void theLeaderboardStartsOnMondayInVietnamAndSharesRanksOnEqualScores() {
        record Row(String getUserId, int getBestScore, long getRounds) implements WordGameAttemptRepository.Ranked {}
        when(attempts.ranking(eq(42L), eq(Mode.VOCABULARY), any(), any())).thenReturn(List.of(
                new Row("u1", 1800, 4), new Row("owner", 1500, 2), new Row("u3", 1500, 1), new Row("u4", 900, 1)));
        when(attempts.bestScoreSince(eq("owner"), eq(42L), eq(Mode.VOCABULARY), any())).thenReturn(1500);
        when(attempts.playersAbove(eq(42L), eq(Mode.VOCABULARY), any(), eq(1500))).thenReturn(List.of("u1"));
        when(attempts.roundsSince(eq("owner"), eq(42L), eq(Mode.VOCABULARY), any())).thenReturn(2L);
        when(internal.value()).thenReturn("key");
        when(names.displayNames(eq("key"), anyList())).thenReturn(List.of(
                new LearnerNameClient.DisplayName("u1", "Lan T."), new LearnerNameClient.DisplayName("owner", "Thắng N.")));

        var board = service.leaderboard("owner", 42L, Mode.VOCABULARY);
        assertEquals(LocalDate.of(2026, 11, 30), board.weekStart());
        assertEquals(LocalDate.of(2026, 12, 6), board.weekEnd());
        assertEquals(LocalDateTime.of(2026, 11, 29, 17, 0), service.weekStart(), "Monday 00:00 in Vietnam, stored in UTC");
        assertEquals(List.of(1, 2, 2, 4), board.entries().stream().map(WordGameService.Entry::rank).toList());
        assertEquals(List.of("Lan T.", "Thắng N.", "Học viên", "Học viên"), board.entries().stream().map(WordGameService.Entry::displayName).toList());
        assertTrue(board.entries().get(1).me());
        assertEquals(2, board.me().rank());

        when(names.displayNames(any(), anyList())).thenThrow(new RuntimeException("user-service down"));
        assertEquals("Học viên", service.leaderboard("owner", 42L, Mode.VOCABULARY).entries().get(0).displayName());
    }
}
