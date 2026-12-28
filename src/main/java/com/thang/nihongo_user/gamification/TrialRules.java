package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.ExamQuestions.Mix;

import java.util.List;

/**
 * What the cultivation tests ask and when they are passed. The entrance test ("thi vượt cấp") asks {@link #FULL} of
 * every lower level and a stage test asks it once; the tribulation asks {@link #SHORT}.
 */
final class TrialRules {
    private TrialRules() {}

    /** 10 written questions and 10 oral ones: listening, dictation and shadowing. */
    static final Mix FULL = new Mix(4, 2, 4, 3, 3, 4);
    static final Mix SHORT = new Mix(2, 1, 2, 2, 1, 2);
    static final int PER_LEVEL = FULL.total();
    /** Fewest right answers among the oral questions of a level or stage. */
    static final int ORAL_MIN = 7;
    static final int STAGE_PASS = 16;
    /** Fewest right answers in each level. */
    static final int LEVEL_MIN = 14;
    /** Right answers that prove a level: this many on average to pass, or in one level to be placed after it. */
    static final int LEVEL_PASS = 16;

    /** Right answers in a level; {@code oral}: those among its oral questions. */
    record Score(int correct, int oral) {}

    /** {@code placed}: the realm the result opens (the learner keeps a higher one). */
    record Outcome(boolean passed, Realm placed) {}

    /** @param scores right answers of each level, from N5 up to the level below {@code target} */
    static Outcome entrance(List<Score> scores, Realm target) {
        int total = scores.stream().mapToInt(Score::correct).sum();
        if (total >= LEVEL_PASS * scores.size() && scores.stream().allMatch(s -> s.correct() >= LEVEL_MIN && s.oral() >= ORAL_MIN))
            return new Outcome(true, target);
        int proven = 0; // failing never opens the target itself
        while (proven < scores.size() - 1 && scores.get(proven).correct() >= LEVEL_PASS && scores.get(proven).oral() >= ORAL_MIN) proven++;
        return new Outcome(false, Realm.values()[proven]);
    }

    static boolean stagePassed(Score score) { return score.correct() >= STAGE_PASS && score.oral() >= ORAL_MIN; }
}
