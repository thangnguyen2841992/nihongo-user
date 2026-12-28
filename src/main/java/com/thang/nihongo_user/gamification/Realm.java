package com.thang.nihongo_user.gamification;

/**
 * A cultivation realm ("cảnh giới"): one per JLPT level, from N5 to N1. Studying the level fills it from 0 to 100
 * percent (see {@link CultivationMeter}). From the second realm on, a stage opens with a test once enough is studied;
 * from {@link #PERFECT} percent, in the last stage, a tribulation leads to the next realm.
 */
public enum Realm {
    LUYEN_KHI("Luyện Khí"), TRUC_CO("Trúc Cơ"), KET_DAN("Kết Đan"), NGUYEN_ANH("Nguyên Anh"), HOA_THAN("Hóa Thần");

    public static final int PERFECT = 90;
    static final int LAYERS = 13;
    /** Percent at which the early, middle and late stages start. */
    static final int LAST_STAGE = 3;
    private static final int[] STAGES = {0, 35, 70};
    private static final String[] STAGE_NAMES = {"sơ", "trung", "hậu"};

    /** {@code levelXp} of {@code nextLevelXp}: percent points gained inside the stage; full once perfected. */
    public record View(int index, String name, String fullName, String shortName, boolean perfected, int stage,
                       int percent, int levelXp, int nextLevelXp) {}

    private final String title;

    Realm(String title) {
        this.title = title;
    }

    public String title() { return title; }
    public long levelId() { return 5L - ordinal(); }
    /** "N5" … "N1". */
    public String level() { return "N" + levelId(); }
    public Realm next() { return this == HOA_THAN ? null : values()[ordinal() + 1]; }

    /** "Trúc Cơ trung kỳ"; only for realms with stages. */
    String stageName(int stage) { return title + " " + STAGE_NAMES[stage - 1] + " kỳ"; }

    public View view(int percent) { return view(percent, LAST_STAGE); }

    /**
     * @param opened the highest stage whose test is passed: with more studied than it takes, the learner stays there
     *               with a full bar. The layers of the first realm have no tests.
     */
    public View view(int percent, int opened) {
        int p = Math.max(0, Math.min(100, percent));
        boolean layers = this == LUYEN_KHI;
        int last = layers ? LAYERS : LAST_STAGE;
        int limit = layers ? LAYERS : opened;
        int stage = 1;
        while (stage < limit && start(stage + 1) <= p) stage++;
        boolean perfected = p >= PERFECT && stage == last;
        int size = (stage == last ? PERFECT : start(stage + 1)) - start(stage);
        String name = title + (layers ? " tầng " + stage : " " + STAGE_NAMES[stage - 1] + " kỳ");
        String shortName = title + " " + (layers ? stage : STAGE_NAMES[stage - 1]);
        return new View(ordinal(), title, perfected ? name + " · viên mãn" : name, shortName, perfected, stage, p,
                Math.min(size, p - start(stage)), size);
    }

    /** First percent of a stage (from 1); the layers of the first realm share its {@link #PERFECT} percent evenly. */
    int start(int stage) {
        return this == LUYEN_KHI ? ((stage - 1) * PERFECT + LAYERS - 1) / LAYERS : STAGES[stage - 1];
    }
}
