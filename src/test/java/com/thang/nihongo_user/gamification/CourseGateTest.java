package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.repository.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.thang.nihongo_user.gamification.CourseGate.Closed.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CourseGateTest {
    private final CultivationRepository rows = mock(CultivationRepository.class);
    private final TrialRepository trials = mock(TrialRepository.class);
    private final IUserSubscriptionRepository subscriptions = mock(IUserSubscriptionRepository.class);
    private final ICourseRepository courses = mock(ICourseRepository.class);
    private final GrammarQuizAttemptRepository quizzes = mock(GrammarQuizAttemptRepository.class);
    private final CourseGate gate = new CourseGate(rows, trials, subscriptions, courses, quizzes, "2027-01-10T00:00:00");

    private void realm(Realm realm) {
        var row = new Cultivation();
        row.setRealm(realm.ordinal());
        when(rows.findById("u")).thenReturn(Optional.of(row));
    }
    private void hasN4() { when(subscriptions.hasLevelAccess("u", 4L)).thenReturn(true); }

    @Test void withN3AloneTheDungeonLeadsIn() {
        assertEquals(DUNGEON, gate.closed("u", 3L), "a newcomer has no row yet");
        realm(Realm.LUYEN_KHI);
        assertEquals(DUNGEON, gate.closed("u", 3L));
        for (Realm realm : new Realm[]{Realm.TRUC_CO, Realm.KET_DAN, Realm.HOA_THAN}) {
            realm(realm);
            assertTrue(gate.open("u", 3L));
        }
        assertTrue(DUNGEON.message().contains("Trúc Cơ") && DUNGEON.message().contains("phó bản Luyện Khí"));
    }

    @Test void withN4TheTeleportArrayLeadsIn() {
        hasN4();
        for (Realm realm : new Realm[]{Realm.LUYEN_KHI, Realm.TRUC_CO}) {
            realm(realm);
            assertEquals(TELEPORT, gate.closed("u", 3L), "the dungeon is no way around it");
        }
        when(trials.existsByUserIdAndTypeAndPassedTrue("u", Trial.Type.TELEPORT)).thenReturn(true);
        assertTrue(gate.open("u", 3L));
    }

    @Test void whoIsAlreadyBeyondN4NeedsNoTeleport() {
        hasN4();
        realm(Realm.KET_DAN);
        assertTrue(gate.open("u", 3L));
    }

    @Test void whoWasAlreadyStudyingN3GoesOn() {
        hasN4();
        realm(Realm.TRUC_CO);
        when(courses.idsOfLevel(3L)).thenReturn(List.of(7L));
        assertFalse(gate.open("u", 3L));
        when(quizzes.existsByUserIdAndCourseIdInAndSubmittedAtBefore("u", List.of(7L), LocalDateTime.of(2027, 1, 10, 0, 0))).thenReturn(true);
        assertTrue(gate.open("u", 3L));
        realm(Realm.LUYEN_KHI);
        assertEquals(DUNGEON, gate.closed("u", 3L), "still below the realm of N3");
    }

    @Test void onlyABeastOfN3ShowsThatItWasStudied() {
        hasN4();
        realm(Realm.TRUC_CO);
        when(trials.wonIslands("u")).thenReturn(List.of(101, 102));
        assertFalse(gate.open("u", 3L));
        when(trials.wonIslands("u")).thenReturn(List.of(101, 1));
        assertTrue(gate.open("u", 3L));
    }

    @Test void otherLevelsAreOpenToEveryone() {
        hasN4();
        for (Long level : new Long[]{1L, 2L, 4L, 5L, null}) assertTrue(gate.open("u", level));
        verifyNoInteractions(rows);
    }
}
