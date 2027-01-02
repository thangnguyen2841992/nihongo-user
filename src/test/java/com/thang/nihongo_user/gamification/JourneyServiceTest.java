package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CourseStatus;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.service.CourseProgressService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JourneyServiceTest {
    private final ICourseRepository courses = mock(ICourseRepository.class);
    private final IUserSubscriptionRepository subscriptions = mock(IUserSubscriptionRepository.class);
    private final CourseProgressService progress = mock(CourseProgressService.class);
    private final XpLedger ledger = mock(XpLedger.class);
    private final GamificationService game = mock(GamificationService.class);
    private final XpEventRepository events = mock(XpEventRepository.class);
    private final CourseGate gate = mock(CourseGate.class);
    private final JourneyService service = new JourneyService(courses, subscriptions, progress, ledger, game, events, gate);

    private void course(int lessons, Set<Long> finished) {
        var course = new Course();
        course.setCourseId(5L); course.setCourseName("N4 Minna"); course.setLevelId(2L); course.setActive(CourseStatus.ACTIVE);
        when(courses.findById(5L)).thenReturn(Optional.of(course));
        when(subscriptions.existsActive("u", 5L)).thenReturn(true);
        List<IStaffClient.LessonChecklistItem> items = new ArrayList<>();
        for (long i = 1; i <= lessons; i++) items.add(new IStaffClient.LessonChecklistItem(i, "Bài " + i, 9L, 3));
        when(progress.lessons(2L)).thenReturn(items);
        when(progress.finished(eq("u"), anyMap())).thenReturn(finished);
        when(ledger.award(any())).thenReturn(true);
        when(game.grant(anyString(), any())).thenReturn(Optional.empty());
    }

    @Test void stopsAreSpreadFromTokyoToOkinawa() {
        assertEquals(0, JourneyService.cityOf(0, 1));
        int last = JourneyService.CITIES.size() - 1;
        for (int n : new int[]{2, 5, 13, 25, 50}) {
            assertEquals(0, JourneyService.cityOf(0, n));
            assertEquals(last, JourneyService.cityOf(n - 1, n), "n=" + n);
            for (int i = 1; i < n; i++) assertTrue(JourneyService.cityOf(i, n) >= JourneyService.cityOf(i - 1, n));
        }
    }

    @Test void currentStopIsTheFirstUnfinishedLessonAndUnlocksItsCity() {
        course(26, Set.of(1L, 2L, 3L));
        var journey = service.journey("u", 5L);
        assertEquals(26, journey.totalStops());
        assertEquals(3, journey.doneStops());
        assertEquals(3, journey.currentStop());
        assertTrue(journey.stops().get(3).current());
        assertEquals(3 * JourneyService.STOP_XP, journey.xpEarned());
        assertTrue(journey.cities().get(0).reached());
        assertFalse(journey.cities().get(12).reached());
        assertTrue(journey.cities().get(0).scenarios().stream().anyMatch(s -> s.id().equals("KONBINI")));
        verify(game, never()).grant(anyString(), eq(Badge.JOURNEY_HALF));
    }

    @Test void stopsRewardedBeforeAreNotAwardedAgain() {
        course(3, Set.of(1L, 2L));
        when(events.sourceKeys("u", XpKind.JOURNEY)).thenReturn(List.of("journey:1"));
        var journey = service.journey("u", 5L);
        assertEquals(JourneyService.STOP_XP, journey.xpEarned());
        verify(ledger, times(1)).award(any());
    }

    @Test void halfAndFullJourneysGrantBadges() {
        course(4, Set.of(1L, 2L, 3L, 4L));
        var journey = service.journey("u", 5L);
        assertNull(journey.currentStop());
        assertEquals(100, journey.percent());
        assertTrue(journey.cities().stream().allMatch(c -> c.stops() == 0 || c.reached()));
        verify(game).grant("u", Badge.JOURNEY_HALF);
        verify(game).grant("u", Badge.JOURNEY_END);
    }

    @Test void aGatedCourseSaysWhichRealmItWaitsFor() {
        course(3, Set.of());
        courses.findById(5L).orElseThrow().setLevelId(3L);
        when(gate.closed("u", 3L)).thenReturn(CourseGate.Closed.DUNGEON);
        var refused = assertThrows(ResponseStatusException.class, () -> service.journey("u", 5L));
        assertEquals(403, refused.getStatusCode().value());
        assertTrue(refused.getReason().contains("Trúc Cơ"));
        verifyNoInteractions(progress);
    }

    @Test void needsAnActiveSubscription() {
        course(3, Set.of());
        when(subscriptions.existsActive("u", 5L)).thenReturn(false);
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.journey("u", 5L)).getStatusCode().value());
    }
}
