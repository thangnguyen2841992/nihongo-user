package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.FlashcardAttempt;
import com.thang.nihongo_user.repository.FlashcardAttemptRepository;
import com.thang.nihongo_user.service.FlashcardScoreService.Submission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FlashcardScoreServiceTest {
    private final VocabularyDeckService decks = mock(VocabularyDeckService.class);
    private final FlashcardAttemptRepository attempts = mock(FlashcardAttemptRepository.class);
    private final FlashcardScoreService service = new FlashcardScoreService(decks, attempts);

    private static VocabularyDeckService.Card card(int number, int unit) {
        return new VocabularyDeckService.Card(number, unit, "語", "ご", "nghĩa", "", "", "");
    }

    @BeforeEach void setUp() {
        service.clock = Clock.fixed(Instant.parse("2026-12-04T02:00:00Z"), ZoneOffset.UTC);
        when(decks.get("u", 42L)).thenReturn(new VocabularyDeckService.Deck("minna", "Minna II", "N4", 4,
                List.of(card(1, 27), card(2, 27), card(3, 27), card(4, 28))));
        when(attempts.bestPercent(any(), any(), any(), anyInt())).thenReturn(-1);
        when(attempts.save(any())).thenAnswer(i -> { FlashcardAttempt a = i.getArgument(0); a.setId(5L); return a; });
    }

    @Test void scoresTheShareOfCardsRememberedTheFirstTime() {
        var result = service.submit("u", 42L, new Submission(27, List.of(1, 3), List.of(2)));
        assertEquals(3, result.total());
        assertEquals(2, result.remembered());
        assertEquals(66, result.percent());
        assertFalse(result.newBest(), "first round of the lesson");
        verify(attempts).save(argThat(a -> a.getUnit() == 27 && a.getPercent() == 66 && "minna".equals(a.getDeckId())));

        when(attempts.bestPercent("u", 42L, "minna", 27)).thenReturn(66);
        var better = service.submit("u", 42L, new Submission(27, List.of(1, 2, 3), List.of()));
        assertEquals(100, better.percent());
        assertTrue(better.newBest());
    }

    @Test void aRoundMustRateEveryCardOfTheLessonExactlyOnce() {
        assertThrows(ResponseStatusException.class, () -> service.submit("u", 42L, new Submission(27, List.of(1), List.of(2))), "card 3 missing");
        assertThrows(ResponseStatusException.class, () -> service.submit("u", 42L, new Submission(27, List.of(1, 2, 3), List.of(3))), "card 3 twice");
        assertThrows(ResponseStatusException.class, () -> service.submit("u", 42L, new Submission(27, List.of(1, 2, 3, 4), List.of())), "card of another lesson");
        assertThrows(ResponseStatusException.class, () -> service.submit("u", 42L, new Submission(99, List.of(1), List.of())));
        verify(attempts, never()).save(any());
    }
}
