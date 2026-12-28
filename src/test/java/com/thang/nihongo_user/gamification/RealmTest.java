package com.thang.nihongo_user.gamification;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static com.thang.nihongo_user.gamification.Realm.*;
import static com.thang.nihongo_user.gamification.TrialRules.entrance;
import static org.junit.jupiter.api.Assertions.*;

class RealmTest {
    @Test void realmsFollowTheJlptLevels() {
        assertEquals(List.of(5L, 4L, 3L, 2L, 1L), java.util.Arrays.stream(Realm.values()).map(Realm::levelId).toList());
        assertEquals("N3", KET_DAN.level());
        assertEquals(TRUC_CO, LUYEN_KHI.next());
        assertNull(HOA_THAN.next());
    }

    @Test void stagesStartAtTheirPercent() {
        assertEquals("Luyện Khí tầng 1", LUYEN_KHI.view(0).fullName());
        assertEquals("Luyện Khí tầng 13", LUYEN_KHI.view(89).fullName());
        assertEquals("Luyện Khí tầng 13 · viên mãn", LUYEN_KHI.view(90).fullName());
        assertEquals("Trúc Cơ sơ kỳ", TRUC_CO.view(34).fullName());
        assertEquals("Trúc Cơ trung kỳ", TRUC_CO.view(35).fullName());
        assertEquals("Trúc Cơ hậu kỳ", TRUC_CO.view(70).fullName());
        assertFalse(TRUC_CO.view(89).perfected());
        assertTrue(TRUC_CO.view(90).perfected());
    }

    @Test void everyLayerCanBeReached() {
        assertEquals(IntStream.rangeClosed(1, 13).boxed().toList(),
                IntStream.rangeClosed(0, 100).map(p -> LUYEN_KHI.view(p).stage()).distinct().boxed().toList());
    }

    @Test void progressStaysInsideTheStage() {
        for (Realm realm : Realm.values()) for (int p = 0; p <= 100; p++) {
            var v = realm.view(p);
            assertTrue(v.levelXp() >= 0 && v.levelXp() <= v.nextLevelXp() && v.nextLevelXp() > 0, realm + " " + p + " " + v);
            if (!v.perfected()) assertNotEquals(v.levelXp(), v.nextLevelXp());
        }
    }

    @Test void entranceNeeds95PercentOfAllLevels() {
        assertEquals(new TrialRules.Outcome(true, KET_DAN), entrance(List.of(19, 19), KET_DAN));
        assertEquals(new TrialRules.Outcome(true, KET_DAN), entrance(List.of(18, 20), KET_DAN));
        assertEquals(new TrialRules.Outcome(false, TRUC_CO), entrance(List.of(19, 18), KET_DAN));
        assertEquals(new TrialRules.Outcome(false, LUYEN_KHI), entrance(List.of(18, 19), KET_DAN)); // N5 is not solid
        assertEquals(new TrialRules.Outcome(true, TRUC_CO), entrance(List.of(19), TRUC_CO));
        assertEquals(new TrialRules.Outcome(false, LUYEN_KHI), entrance(List.of(18), TRUC_CO));
        assertEquals(new TrialRules.Outcome(true, NGUYEN_ANH), entrance(List.of(19, 19, 19), NGUYEN_ANH));
        assertEquals(new TrialRules.Outcome(false, KET_DAN), entrance(List.of(20, 20, 16), NGUYEN_ANH));
    }

    @Test void everyTestNeeds95Percent() {
        assertEquals(List.of(19, 38, 57), List.of(TrialRules.pass(20), TrialRules.pass(40), TrialRules.pass(60)));
        assertEquals(10, TrialRules.pass(10), "never rounded down");
        assertEquals(20, TrialRules.MIX.total());
        assertEquals(10, TrialRules.MIX.heard());
    }

    @Test void aStageWaitsForItsTest() {
        var waiting = TRUC_CO.view(95, 1);
        assertEquals("Trúc Cơ sơ kỳ", waiting.fullName());
        assertFalse(waiting.perfected());
        assertEquals(waiting.nextLevelXp(), waiting.levelXp());
        assertEquals("Trúc Cơ trung kỳ", TRUC_CO.view(95, 2).fullName());
        assertEquals("Trúc Cơ sơ kỳ", TRUC_CO.view(10, 3).fullName());
        assertTrue(TRUC_CO.view(95, 3).perfected());
        assertEquals("Luyện Khí tầng 13 · viên mãn", LUYEN_KHI.view(95, 1).fullName());
    }
}
