package com.thang.nihongo_user.gamification;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CourseGateTest {
    private final CultivationRepository rows = mock(CultivationRepository.class);
    private final CourseGate gate = new CourseGate(rows);

    private void realm(Realm realm) {
        var row = new Cultivation();
        row.setRealm(realm.ordinal());
        when(rows.findById("u")).thenReturn(Optional.of(row));
    }

    @Test void n3WaitsForTrucCo() {
        assertFalse(gate.open("u", 3L), "a newcomer has no row yet");
        realm(Realm.LUYEN_KHI);
        assertFalse(gate.open("u", 3L));
        for (Realm realm : new Realm[]{Realm.TRUC_CO, Realm.KET_DAN, Realm.HOA_THAN}) {
            realm(realm);
            assertTrue(gate.open("u", 3L));
        }
        assertTrue(CourseGate.closed(3L).contains("Trúc Cơ"));
        assertTrue(CourseGate.closed(3L).contains("phó bản Luyện Khí"));
    }

    @Test void otherLevelsAreOpenToEveryone() {
        for (Long level : new Long[]{1L, 2L, 4L, 5L, null}) assertTrue(gate.open("u", level));
        verifyNoInteractions(rows);
    }
}
