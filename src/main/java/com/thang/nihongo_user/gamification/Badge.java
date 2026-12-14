package com.thang.nihongo_user.gamification;

import java.util.function.Predicate;

/** Badges a learner can earn. Titles and descriptions are shown in Vietnamese; icons are Bootstrap Icons. */
public enum Badge {
    FIRST_XP("Khởi đầu", "Nhận những điểm kinh nghiệm đầu tiên.", "bi-stars", s -> s.totalXp() > 0),
    STREAK_3("Đốm lửa", "Học 3 ngày liên tiếp.", "bi-fire", s -> s.longestStreak() >= 3),
    STREAK_7("Một tuần bền bỉ", "Học 7 ngày liên tiếp.", "bi-calendar-check", s -> s.longestStreak() >= 7),
    STREAK_30("Samurai kiên trì", "Học 30 ngày liên tiếp.", "bi-shield-fill-check", s -> s.longestStreak() >= 30),
    XP_500("Học trò chăm chỉ", "Đạt 500 XP.", "bi-award", s -> s.totalXp() >= 500),
    XP_2000("Senpai", "Đạt 2.000 XP.", "bi-trophy", s -> s.totalXp() >= 2000),
    XP_10000("Sensei", "Đạt 10.000 XP.", "bi-gem", s -> s.totalXp() >= 10000),
    QUEST_DAY("Xong việc trong ngày", "Hoàn thành cả 3 nhiệm vụ của một ngày.", "bi-check2-all", s -> s.questDays() >= 1),
    QUEST_7("Thợ săn nhiệm vụ", "Hoàn thành đủ nhiệm vụ ngày trong 7 ngày.", "bi-bullseye", s -> s.questDays() >= 7),
    COMBO_15("Combo bất tận", "Trả lời đúng 15 câu liên tiếp trong Game phản xạ.", "bi-lightning-charge", s -> s.maxCombo() >= 15),
    SCORE_2000("Phản xạ thần tốc", "Đạt 2.000 điểm trong một ván Game phản xạ.", "bi-speedometer2", s -> s.bestScore() >= 2000),
    AI_GOAL("Tự tin giao tiếp", "Hoàn thành nhiệm vụ trong một buổi hội thoại AI.", "bi-chat-heart", s -> s.aiGoals() >= 1),
    AI_QUEST("Thám tử nhí", "Giải được một nhiệm vụ bí ẩn bằng tiếng Nhật.", "bi-search-heart", s -> s.aiQuests() >= 1),
    BOSS_1("Diệt trùm", "Hạ gục Boss tuần lần đầu.", "bi-emoji-dizzy", s -> s.bosses() >= 1),
    BOSS_5("Khắc tinh lỗi sai", "Hạ gục Boss tuần 5 lần.", "bi-hammer", s -> s.bosses() >= 5),
    DUEL_WIN("Kiếm sĩ", "Thắng một trận đấu 1–1.", "bi-person-arms-up", s -> s.duelWins() >= 1),
    LEAGUE_UP("Thăng hạng", "Được thăng hạng ở giải đấu tuần.", "bi-graph-up-arrow", s -> s.promotions() >= 1),
    JOURNEY_HALF("Lữ khách", "Đi được nửa chặng hành trình của một khóa học.", "bi-signpost-2", s -> s.journeyHalf()),
    JOURNEY_END("Về đích", "Hoàn thành mọi chặng hành trình của một khóa học.", "bi-flag-fill", s -> s.journeyEnd()),
    SHADOW_20("Cái loa phát thanh", "Luyện nói theo (shadowing) đạt 20 câu.", "bi-mic", s -> s.shadowLines() >= 20),
    DICTATION_20("Tai thính", "Chép chính tả đúng 20 câu.", "bi-headphones", s -> s.dictations() >= 20),
    KANJI_50("Thư pháp gia", "Viết đúng thứ tự nét 50 chữ kanji.", "bi-brush", s -> s.kanjiWritten() >= 50),
    FRIENDS_3("Hội bạn học", "Kết bạn với 3 người.", "bi-people-fill", s -> s.friends() >= 3),
    // Seasonal event badges are granted during their event (SeasonalEvents.BADGE_XP XP inside the event's days).
    EVENT_TET("Tết học chăm", "Kiếm 200 XP trong sự kiện Tết Nguyên Đán.", "bi-flower2", s -> false),
    EVENT_HANAMI("Ngắm hoa anh đào", "Kiếm 200 XP trong mùa Hanami.", "bi-flower1", s -> false),
    EVENT_TANABATA("Điều ước Tanabata", "Kiếm 200 XP trong tuần lễ Tanabata.", "bi-stars", s -> false),
    EVENT_MOMIJI("Lá đỏ mùa thu", "Kiếm 200 XP trong mùa Momiji.", "bi-tree", s -> false),
    EVENT_SHOGATSU("Năm mới Nhật Bản", "Kiếm 200 XP trong dịp Shōgatsu.", "bi-sun", s -> false);

    private final String title;
    private final String description;
    private final String icon;
    private final Predicate<Stats> rule;

    Badge(String title, String description, String icon, Predicate<Stats> rule) {
        this.title = title;
        this.description = description;
        this.icon = icon;
        this.rule = rule;
    }

    public String title() { return title; }
    public String description() { return description; }
    public String icon() { return icon; }
    boolean earned(Stats stats) { return rule.test(stats); }

    /**
     * What badges are checked against. Implementations may compute each value only when it is asked for, so a
     * badge that is already earned costs no query.
     */
    public interface Stats {
        long totalXp();
        int longestStreak();
        long questDays();
        int maxCombo();
        int bestScore();
        long aiGoals();
        long aiQuests();
        long bosses();
        long duelWins();
        long promotions();
        boolean journeyHalf();
        boolean journeyEnd();
        long shadowLines();
        long dictations();
        long kanjiWritten();
        long friends();
    }
}
