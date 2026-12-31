package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.ExamQuestions.Mix;

import java.util.List;
import java.util.stream.IntStream;

/**
 * What the cultivation tests ask and when they are passed. A stage test and the tribulation ask {@link #MIX} once; the
 * entrance test ("thi vượt cấp") asks it of every lower level.
 */
final class TrialRules {
    private TrialRules() {}

    /** 10 written questions and 10 heard ones, answered by typing or speaking. */
    static final Mix MIX = new Mix(4, 2, 4, 10);
    static final int PER_LEVEL = MIX.total();
    private static final int PASS_PERCENT = 95;

    /** Fewest right answers that pass {@code questions}. */
    static int pass(int questions) { return (questions * PASS_PERCENT + 99) / 100; }

    /** Hư Thiên Điện: each floor asks 3 written questions, then one to hear. */
    static final int FLOORS = 5, PER_FLOOR = 4;
    private static final int PALACE_SHIELD = 3;

    /** Wrong answers a test forgives. */
    static int allowed(Trial.Type type, int questions) {
        return type == Trial.Type.VOID_PALACE ? PALACE_SHIELD : questions - pass(questions);
    }

    /** Whether each answer is judged at once, and the test stops with one wrong answer too many. */
    static boolean live(Trial.Type type) {
        return type == Trial.Type.TRIBULATION || type == Trial.Type.VOID_PALACE;
    }

    /** Level of each floor, from the lowest: harder on the way up, to {@code top}, the highest level asked. */
    static List<Realm> floors(Realm top) {
        return IntStream.range(0, FLOORS)
                .mapToObj(floor -> Realm.values()[Math.max(0, top.ordinal() - (FLOORS - 1 - floor) / 2)]).toList();
    }

    /** {@code placed}: the realm the result opens (the learner keeps a higher one). */
    record Outcome(boolean passed, Realm placed) {}

    /** @param correct right answers of each level, from N5 up to the level below {@code target} */
    static Outcome entrance(List<Integer> correct, Realm target) {
        if (correct.stream().mapToInt(Integer::intValue).sum() >= pass(PER_LEVEL * correct.size())) return new Outcome(true, target);
        int proven = 0; // failing never opens the target itself
        while (proven < correct.size() - 1 && correct.get(proven) >= pass(PER_LEVEL)) proven++;
        return new Outcome(false, Realm.values()[proven]);
    }
}
