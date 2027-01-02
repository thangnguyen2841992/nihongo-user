package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.ExamQuestions.Mix;

import java.util.List;
import java.util.stream.IntStream;

/**
 * What the cultivation tests ask and when they are passed. All but the palace and the beasts ask {@link #MIX} of one level.
 */
final class TrialRules {
    private TrialRules() {}

    /** 10 written questions and 10 heard ones, answered by typing or speaking. */
    static final Mix MIX = new Mix(4, 2, 4, 10);
    static final int PER_LEVEL = MIX.total();
    private static final int PASS_PERCENT = 95;

    /** Fewest right answers that pass {@code questions}. */
    static int pass(int questions) { return (questions * PASS_PERCENT + 99) / 100; }

    /** The beast of an island asks about its chapter: words, kanji, grammar and sentences to hear. */
    static final Mix ISLAND_MIX = new Mix(3, 2, 5, 5);
    private static final int ISLAND_SHIELD = 2;

    /** Hư Thiên Điện: each floor asks 3 written questions, then one to hear. */
    static final int FLOORS = 5, PER_FLOOR = 4;
    private static final int PALACE_SHIELD = 3;

    /** Wrong answers a test forgives. */
    static int allowed(Trial.Type type, int questions) {
        return switch (type) {
            case VOID_PALACE -> PALACE_SHIELD;
            case ISLAND -> ISLAND_SHIELD;
            default -> questions - pass(questions);
        };
    }

    /** Whether each answer is judged at once, and the test stops with one wrong answer too many. */
    static boolean live(Trial.Type type) {
        return type == Trial.Type.TRIBULATION || type == Trial.Type.DUNGEON || type == Trial.Type.VOID_PALACE
                || type == Trial.Type.ISLAND;
    }

    /** Level of each floor, from the lowest: harder on the way up, to {@code top}, the highest level asked. */
    static List<Realm> floors(Realm top) {
        return IntStream.range(0, FLOORS)
                .mapToObj(floor -> Realm.values()[Math.max(0, top.ordinal() - (FLOORS - 1 - floor) / 2)]).toList();
    }
}
