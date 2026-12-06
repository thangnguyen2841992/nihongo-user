package com.thang.nihongo_user.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GeminiUsageTest {
    @Test void quotaDayFollowsPacificTimeNotVietnamTime() {
        // 14:59 in Vietnam (UTC+7) on 5 Dec is still 4 Dec in California (UTC-8).
        assertEquals(LocalDate.of(2026, 12, 4), GeminiUsage.quotaDay(Instant.parse("2026-12-05T07:59:00Z")));
        assertEquals(LocalDate.of(2026, 12, 5), GeminiUsage.quotaDay(Instant.parse("2026-12-05T08:00:00Z")));
    }

    @Test void quotaResetsAtPacificMidnightWhichIsThreePmInVietnamInWinter() {
        assertEquals(Instant.parse("2026-12-05T08:00:00Z"), GeminiUsage.resetsAt(Instant.parse("2026-12-05T04:00:00Z")));
    }

    @Test void modelIsReadFromTheRequestPath() {
        assertEquals("gemini-3.1-flash-lite", GeminiUsage.modelOf("/v1beta/models/gemini-3.1-flash-lite:generateContent"));
        assertNull(GeminiUsage.modelOf("/v1beta/files"));
        assertNull(GeminiUsage.modelOf(null));
    }

    @Test void limitsAreReadFromConfigAndBadEntriesSkipped() {
        assertEquals(Map.of("gemini-3.1-flash-lite", 500, "gemini-3.5-flash-lite", 1000),
                GeminiUsage.parseLimits(" gemini-3.1-flash-lite = 500 ,gemini-3.5-flash-lite=1000, broken, x=abc, y=0"));
        assertTrue(GeminiUsage.parseLimits("").isEmpty());
    }
}
