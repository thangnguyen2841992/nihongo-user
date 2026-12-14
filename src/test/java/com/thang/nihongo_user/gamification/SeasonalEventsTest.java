package com.thang.nihongo_user.gamification;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class SeasonalEventsTest {
    @Test void findsEventsIncludingOnesAcrossNewYear() {
        assertEquals("TET", SeasonalEvents.on(LocalDate.of(2027, 2, 6)).orElseThrow().code());
        assertEquals("SHOGATSU", SeasonalEvents.on(LocalDate.of(2026, 12, 31)).orElseThrow().code());
        assertEquals("SHOGATSU", SeasonalEvents.on(LocalDate.of(2027, 1, 2)).orElseThrow().code());
        assertEquals("TANABATA", SeasonalEvents.on(LocalDate.of(2027, 7, 7)).orElseThrow().code());
        assertTrue(SeasonalEvents.on(LocalDate.of(2026, 12, 11)).isEmpty());
        assertEquals(1, SeasonalEvents.multiplier(LocalDate.of(2026, 12, 11)));
        assertEquals(2, SeasonalEvents.multiplier(LocalDate.of(2026, 3, 25)));
    }

    @Test void nextEventIsTheNearestToCome() {
        var next = SeasonalEvents.next(LocalDate.of(2026, 12, 11)).orElseThrow();
        assertEquals("SHOGATSU", next.code());
        assertEquals(LocalDate.of(2026, 12, 29), next.start());
        assertEquals("TET", SeasonalEvents.next(LocalDate.of(2027, 1, 10)).orElseThrow().code());
    }
}
