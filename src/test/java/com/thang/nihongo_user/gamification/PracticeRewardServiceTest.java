package com.thang.nihongo_user.gamification;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PracticeRewardServiceTest {
    private final XpEventRepository events = mock(XpEventRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final PracticeRewardService service = new PracticeRewardService(events, publisher);

    @Test void rewardsOneKanjiOnceADayWithinTheCap() {
        assertEquals(PracticeRewardService.KANJI_XP, service.kanji("u", new PracticeRewardService.Kanji("漢", 1)).xp());
        verify(publisher).publishEvent(any(GameEvents.XpEarned.class));
        assertEquals(0, service.kanji("u", new PracticeRewardService.Kanji("字", 9)).xp(), "too many mistakes");
        when(events.countKindOn(eq("u"), eq(XpKind.KANJI_WRITE), any())).thenReturn((long) PracticeRewardService.KANJI_DAILY);
        assertEquals(0, service.kanji("u", new PracticeRewardService.Kanji("字", 0)).xp(), "daily cap");
    }

    @Test void onlyOneKanjiIsAccepted() {
        assertThrows(ResponseStatusException.class, () -> service.kanji("u", new PracticeRewardService.Kanji("あ", 0)));
        assertThrows(ResponseStatusException.class, () -> service.kanji("u", new PracticeRewardService.Kanji("漢字", 0)));
        assertThrows(ResponseStatusException.class, () -> service.kanji("u", null));
    }
}
