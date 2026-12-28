package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.ExamQuestions.Mix;

import java.util.List;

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
