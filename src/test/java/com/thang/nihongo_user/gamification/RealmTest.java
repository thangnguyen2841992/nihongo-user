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

    @Test void entranceNeedsTheTotalAndEveryLevel() {
        assertEquals(new TrialRules.Outcome(true, KET_DAN), entrance(scores(18, 14), KET_DAN));
        assertEquals(new TrialRules.Outcome(false, TRUC_CO), entrance(scores(19, 13), KET_DAN)); // 32, but 13 in N4
        assertEquals(new TrialRules.Outcome(false, TRUC_CO), entrance(scores(17, 11), KET_DAN));
        assertEquals(new TrialRules.Outcome(false, LUYEN_KHI), entrance(scores(15, 16), KET_DAN)); // 31, N5 under 16
        assertEquals(new TrialRules.Outcome(true, TRUC_CO), entrance(scores(16), TRUC_CO));
        assertEquals(new TrialRules.Outcome(false, LUYEN_KHI), entrance(scores(15), TRUC_CO));
        assertEquals(new TrialRules.Outcome(true, NGUYEN_ANH), entrance(scores(16, 16, 16), NGUYEN_ANH));
        assertEquals(new TrialRules.Outcome(false, KET_DAN), entrance(scores(20, 20, 13), NGUYEN_ANH));
    }

    /** Right answers with a perfect oral part. */
    private static List<TrialRules.Score> scores(int... correct) {
        return java.util.Arrays.stream(correct).mapToObj(n -> new TrialRules.Score(n, 10)).toList();
    }

    @Test void theOralPartHasItsOwnPassMark() {
        assertTrue(TrialRules.stagePassed(new TrialRules.Score(16, 7)));
        assertFalse(TrialRules.stagePassed(new TrialRules.Score(16, 6)));
        assertFalse(TrialRules.stagePassed(new TrialRules.Score(15, 10)));
        assertFalse(entrance(List.of(new TrialRules.Score(16, 6)), TRUC_CO).passed());
        assertEquals(new TrialRules.Outcome(false, LUYEN_KHI), entrance(List.of(new TrialRules.Score(16, 6), new TrialRules.Score(20, 10)), KET_DAN));
        assertEquals(20, TrialRules.FULL.total());
        assertEquals(10, TrialRules.FULL.oral());
        assertEquals(TrialService.TRIBULATION_QUESTIONS, TrialRules.SHORT.total());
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
