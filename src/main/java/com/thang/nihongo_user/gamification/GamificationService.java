package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.repository.IUserExerciseAttemptRepository;
import com.thang.nihongo_user.repository.StudyActivityRepository;
import com.thang.nihongo_user.repository.WordGameAttemptRepository;
import com.thang.nihongo_user.service.StudyProgressService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Supplier;

/**
 * The learner's game layer: XP and level, daily quests, the study streak with streak freezes, and badges.
 *
 * <p>Streak: a day counts when the learner did anything that records study activity or earns XP. A learner holds up
 * to {@link #MAX_FREEZES} streak freezes and earns one every {@link #FREEZE_EVERY} days of streak. When the learner
 * comes back after missing days and holds enough freezes to cover all of them, the freezes are used up and the streak
 * goes on. Freezes are applied when the learner's game status is read ({@link #today}), which the app does on load.
 */
@Service
@RequiredArgsConstructor
public class GamificationService {
    public static final int MAX_FREEZES = 2;
    public static final int FREEZE_EVERY = 7;
    public static final int QUEST_XP = 10;
    public static final int QUEST_BONUS_XP = 20;
    /** Days of history read for streaks (same bound as the study dashboard). */
    static final int STREAK_HISTORY_DAYS = 400;

    /** Daily quests: one XP goal every day plus two others chosen per learner and day. */
    public enum Quest {
        XP_GOAL("Kiếm 50 XP hôm nay", "bi-lightning", 50),
        CARDS("Ôn 5 thẻ ghi nhớ", "bi-arrow-repeat", 5),
        WRONG("Luyện lại 2 câu từng làm sai", "bi-bandaid", 2),
        WORD_GAME("Chơi 1 ván Game phản xạ", "bi-controller", 1),
        AI_LINES("Nói 3 câu với bạn AI", "bi-chat-dots", 3),
        LESSON("Nộp bài tập của 1 bài học", "bi-pencil-square", 1),
        SHADOWING("Luyện nói theo 3 câu (shadowing)", "bi-mic", 3),
        DICTATION("Chép chính tả đúng 3 câu", "bi-headphones", 3),
        KANJI("Viết đúng thứ tự nét 5 chữ kanji", "bi-brush", 5);

        private final String title;
        private final String icon;
        private final int target;

        Quest(String title, String icon, int target) {
            this.title = title;
            this.icon = icon;
            this.target = target;
        }

        public String title() { return title; }
        public String icon() { return icon; }
        public int target() { return target; }
    }

    public record QuestView(String code, String title, String icon, int progress, int target, boolean done, int xp) {}
    public record BadgeView(String code, String title, String description, String icon, boolean earned,
                            LocalDateTime earnedAt) {}
    /** A seasonal event running today ({@code active}) or the next one to come. */
    public record EventView(String code, String title, String icon, String description, LocalDate start, LocalDate end,
                            boolean active, int multiplier, long xp, int goal, boolean badgeEarned) {}
    public record Today(LocalDate day, long totalXp, int level, long levelXp, long nextLevelXp, long xpToday,
                        int streak, int longestStreak, boolean activeToday, int freezes, int maxFreezes,
                        int freezesUsed, boolean freezeEarned, List<QuestView> quests, boolean allQuestsDone,
                        List<BadgeView> newBadges, long coins, String frame, String title, EventView event,
                        Realm.View realm, boolean tribulationReady, boolean stageReady) {
        Today withoutNotices() {
            return new Today(day, totalXp, level, levelXp, nextLevelXp, xpToday, streak, longestStreak, activeToday,
                    freezes, maxFreezes, 0, false, quests, allQuestsDone, newBadges, coins, frame, title, event,
                    realm, tribulationReady, stageReady);
        }
    }
    public record Profile(long totalXp, int level, long levelXp, long nextLevelXp, int streak, int longestStreak,
                          int freezes, List<BadgeView> badges) {}

    private final XpLedger ledger;
    private final XpEventRepository events;
    private final UserBadgeRepository badges;
    private final StudyActivityRepository activities;
    private final IUserExerciseAttemptRepository attempts;
    private final WordGameAttemptRepository wordGames;
    private final LeagueMemberRepository league;
    private final TodayCache cache;
    private final FriendshipRepository friendships;
    Clock clock = Clock.systemDefaultZone();
    private LeagueService leagues;
    private TrialService trials;

    /** Loading the app also enters the learner in this week's league; optional for tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setLeagues(LeagueService leagues) {
        this.leagues = leagues;
    }

    /** The realm shown with today's status; optional for tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setTrials(TrialService trials) {
        this.trials = trials;
    }

    // ------------------------------------------------------------------ levels

    /** XP needed to reach a level: 25·(level−1)², so level 2 at 25 XP, 5 at 400, 10 at 2 025. */
    public static long xpForLevel(int level) {
        long n = Math.max(0, level - 1);
        return 25 * n * n;
    }

    public static int level(long totalXp) {
        int level = (int) Math.floor(Math.sqrt(Math.max(0, totalXp) / 25.0)) + 1;
        while (xpForLevel(level + 1) <= totalXp) level++;
        while (level > 1 && xpForLevel(level) > totalXp) level--;
        return level;
    }

    // ------------------------------------------------------------------ today

    /**
     * Today's status: applies streak freezes, rewards finished quests, grants new badges. Called when the app loads,
     * so it is the moment freezes and quest rewards happen.
     */
    @Transactional
    public Today today(String userId) {
        return today(userId, null);
    }

    /** {@code email}: from the sign-in token, kept for study e-mails (weekly report, streak reminder). */
    @Transactional
    public Today today(String userId, String email) {
        LocalDate today = LocalDate.now(clock);
        Today cached = cache.get(userId, today);
        if (cached != null) return cached;
        Today computed = compute(userId, today, email);
        // One-off notices (freezes used or earned) are told once; badges stay until marked as seen.
        cache.put(userId, today, computed.withoutNotices());
        return computed;
    }

    private Today compute(String userId, LocalDate today, String email) {
        if (leagues != null) {
            try {
                leagues.join(userId);
            } catch (RuntimeException unavailable) {
                // The league is a bonus: today's status still loads without it.
                org.slf4j.LoggerFactory.getLogger(GamificationService.class).warn("Cannot join the league: {}", unavailable.toString());
            }
        }
        var cultivation = new TrialService.Brief(null, false, false);
        if (trials != null) {
            try {
                // Before the profile is locked: it may ask staff-service for the lessons.
                cultivation = trials.brief(userId);
            } catch (RuntimeException unavailable) {
                org.slf4j.LoggerFactory.getLogger(GamificationService.class).warn("Cannot read the realm: {}", unavailable.toString());
            }
        }
        GameProfile profile = ledger.profile(userId);
        if (email != null && email.length() <= 255 && email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                && !email.equals(profile.getEmail())) profile.setEmail(email);

        // ---- streak and freezes
        TreeSet<LocalDate> dates = activeDates(userId, today);
        int freezesUsed = applyFreezes(userId, profile, dates, today);
        int[] streaks = StudyProgressService.streaks(dates, today);
        boolean activeToday = dates.contains(today);
        boolean freezeEarned = false;
        if (activeToday && streaks[0] > 0 && streaks[0] % FREEZE_EVERY == 0 && !today.equals(profile.getFreezeEarnedOn())
                && profile.getFreezes() < MAX_FREEZES) {
            profile.setFreezes(profile.getFreezes() + 1);
            profile.setFreezeEarnedOn(today);
            freezeEarned = true;
        }

        // ---- quests
        Map<XpKind, XpEventRepository.KindCount> kinds = new EnumMap<>(XpKind.class);
        for (var row : events.kindsOn(userId, today)) kinds.put(row.getKind(), row);
        List<QuestView> quests = new ArrayList<>();
        boolean allDone = true;
        for (Quest quest : questsFor(userId, today)) {
            int progress = (int) Math.min(quest.target(), progress(quest, kinds));
            boolean done = progress >= quest.target();
            if (done) award(userId, "quest:" + today + ":" + quest.name(), XpKind.QUEST, QUEST_XP, today);
            allDone &= done;
            quests.add(new QuestView(quest.name(), quest.title(), quest.icon(), progress, quest.target(), done, QUEST_XP));
        }
        if (allDone) award(userId, "quest-all:" + today, XpKind.QUEST_BONUS, QUEST_BONUS_XP, today);

        // ---- seasonal event (its badge needs SeasonalEvents.BADGE_XP XP inside the event's days)
        EventView eventView = null;
        var running = SeasonalEvents.on(today);
        if (running.isPresent()) {
            var e = running.get();
            long eventXp = events.xpBetween(userId, e.start(), today.plusDays(1));
            boolean earned = badges.existsByUserIdAndBadge(userId, e.badge());
            if (!earned && eventXp >= SeasonalEvents.BADGE_XP) earned = grant(userId, e.badge()).isPresent();
            eventView = new EventView(e.code(), e.title(), e.icon(), e.description(), e.start(), e.end(), true,
                    SeasonalEvents.MULTIPLIER, eventXp, SeasonalEvents.BADGE_XP, earned);
        } else {
            var upcoming = SeasonalEvents.next(today);
            if (upcoming.isPresent()) {
                var e = upcoming.get();
                eventView = new EventView(e.code(), e.title(), e.icon(), e.description(), e.start(), e.end(), false,
                        SeasonalEvents.MULTIPLIER, 0, SeasonalEvents.BADGE_XP, badges.existsByUserIdAndBadge(userId, e.badge()));
            }
        }

        // ---- badges (after the rewards above, which may complete some)
        long total = profile.getTotalXp();
        List<BadgeView> fresh = grantEarned(userId, stats(userId, total, streaks[1]));

        long xpToday = events.xpBetween(userId, today, today.plusDays(1));
        int level = level(total);
        return new Today(today, total, level, total - xpForLevel(level), xpForLevel(level + 1) - xpForLevel(level),
                xpToday, streaks[0], streaks[1], activeToday, profile.getFreezes(), MAX_FREEZES, freezesUsed,
                freezeEarned, quests, allDone, fresh, profile.getCoins(), profile.getEquippedFrame(),
                Cosmetic.titleOf(profile.getEquippedTitle()), eventView,
                cultivation.realm(), cultivation.tribulationReady(), cultivation.stageReady());
    }

    /** Every badge, earned or not, and the learner's totals. Marks earned badges as seen. */
    @Transactional
    public Profile profile(String userId) {
        LocalDate today = LocalDate.now(clock);
        GameProfile profile = ledger.profile(userId);
        int[] streaks = StudyProgressService.streaks(activeDates(userId, today), today);
        grantEarned(userId, stats(userId, profile.getTotalXp(), streaks[1]));
        Map<Badge, UserBadge> earned = new EnumMap<>(Badge.class);
        for (var badge : badges.findByUserIdOrderByEarnedAtAsc(userId)) {
            earned.put(badge.getBadge(), badge);
            badge.setSeen(true);
        }
        cache.evict(userId);
        List<BadgeView> all = new ArrayList<>();
        for (Badge badge : Badge.values()) {
            var mine = earned.get(badge);
            all.add(view(badge, mine == null ? null : mine.getEarnedAt()));
        }
        int level = level(profile.getTotalXp());
        return new Profile(profile.getTotalXp(), level, profile.getTotalXp() - xpForLevel(level),
                xpForLevel(level + 1) - xpForLevel(level), streaks[0], streaks[1], profile.getFreezes(), all);
    }

    /** Grants a badge decided by another feature (e.g. the journey map); returns it when it is new. */
    @Transactional
    public Optional<BadgeView> grant(String userId, Badge badge) {
        if (badges.existsByUserIdAndBadge(userId, badge)) return Optional.empty();
        var row = new UserBadge();
        row.setUserId(userId);
        row.setBadge(badge);
        row.setEarnedAt(LocalDateTime.now(clock));
        badges.save(row);
        cache.evict(userId);
        return Optional.of(view(badge, row.getEarnedAt()));
    }

    // ------------------------------------------------------------------ helpers

    /** Current and longest streak of a learner on a day (freezes included), for study e-mails. */
    @Transactional(readOnly = true)
    public int[] streaks(String userId, LocalDate today) {
        return StudyProgressService.streaks(activeDates(userId, today), today);
    }

    /** Two quests besides the XP goal, the same all day for a learner and different from day to day. */
    static List<Quest> questsFor(String userId, LocalDate day) {
        List<Quest> pool = new ArrayList<>(List.of(Quest.values()));
        pool.remove(Quest.XP_GOAL);
        Collections.shuffle(pool, new Random(31L * userId.hashCode() + day.toEpochDay()));
        List<Quest> picked = new ArrayList<>();
        picked.add(Quest.XP_GOAL);
        picked.addAll(pool.subList(0, 2));
        return picked;
    }

    static long progress(Quest quest, Map<XpKind, XpEventRepository.KindCount> kinds) {
        return switch (quest) {
            // Quest rewards themselves do not count toward the XP goal, and freezes give no XP.
            case XP_GOAL -> kinds.values().stream()
                    .filter(k -> k.getKind() != XpKind.QUEST && k.getKind() != XpKind.QUEST_BONUS)
                    .mapToLong(XpEventRepository.KindCount::getXp).sum();
            case CARDS -> events(kinds, XpKind.CARD);
            case WRONG -> events(kinds, XpKind.WRONG_PRACTICE);
            case WORD_GAME -> events(kinds, XpKind.WORD_GAME);
            case AI_LINES -> events(kinds, XpKind.AI_LINE);
            case LESSON -> events(kinds, XpKind.LESSON);
            case SHADOWING -> events(kinds, XpKind.SHADOWING);
            case DICTATION -> events(kinds, XpKind.DICTATION);
            case KANJI -> events(kinds, XpKind.KANJI_WRITE);
        };
    }

    private static long events(Map<XpKind, XpEventRepository.KindCount> kinds, XpKind kind) {
        var row = kinds.get(kind);
        return row == null ? 0 : row.getEvents();
    }

    private void award(String userId, String key, XpKind kind, int xp, LocalDate day) {
        ledger.award(new GameEvents.XpEarned(userId, key, kind, xp, day));
    }

    /** Days with study activity, a lesson attempt or XP (freezes included), in the recent past. */
    TreeSet<LocalDate> activeDates(String userId, LocalDate today) {
        LocalDate since = today.minusDays(STREAK_HISTORY_DAYS);
        TreeSet<LocalDate> dates = new TreeSet<>(attempts.activeDates(userId, since.atStartOfDay()));
        dates.addAll(activities.activeDates(userId, since));
        dates.addAll(events.activeDates(userId, since));
        return dates;
    }

    /**
     * When the learner missed some days right before today (or yesterday, which still keeps the streak) and holds a
     * freeze for each of them, uses the freezes to fill the gap. Returns the number of freezes used.
     */
    int applyFreezes(String userId, GameProfile profile, TreeSet<LocalDate> dates, LocalDate today) {
        LocalDate yesterday = today.minusDays(1);
        if (profile.getFreezes() <= 0 || dates.contains(today) || dates.contains(yesterday)) return 0;
        LocalDate last = dates.lower(yesterday);
        if (last == null) return 0;
        // Days to cover: after the last active day, up to and including yesterday.
        int gap = (int) ChronoUnit.DAYS.between(last, yesterday);
        if (gap < 1 || gap > profile.getFreezes()) return 0;
        for (LocalDate day = last.plusDays(1); !day.isAfter(yesterday); day = day.plusDays(1)) {
            award(userId, "freeze:" + day, XpKind.FREEZE, 0, day);
            dates.add(day);
        }
        profile.setFreezes(profile.getFreezes() - gap);
        return gap;
    }

    private List<BadgeView> grantEarned(String userId, Badge.Stats stats) {
        Set<Badge> owned = EnumSet.noneOf(Badge.class);
        List<BadgeView> fresh = new ArrayList<>();
        for (var row : badges.findByUserIdOrderByEarnedAtAsc(userId)) {
            owned.add(row.getBadge());
            if (!row.isSeen()) fresh.add(view(row.getBadge(), row.getEarnedAt()));
        }
        for (Badge badge : Badge.values()) {
            if (owned.contains(badge) || !badge.earned(stats)) continue;
            grant(userId, badge).ifPresent(fresh::add);
        }
        return fresh;
    }

    /** Marks badges as shown, so they are not announced again. */
    @Transactional
    public void seen(String userId) {
        for (var row : badges.findByUserIdOrderByEarnedAtAsc(userId)) row.setSeen(true);
        cache.evict(userId);
    }

    private static BadgeView view(Badge badge, LocalDateTime earnedAt) {
        return new BadgeView(badge.name(), badge.title(), badge.description(), badge.icon(), earnedAt != null, earnedAt);
    }

    /** Badge statistics, each read from the database only when a badge rule asks for it. */
    private Badge.Stats stats(String userId, long totalXp, int longestStreak) {
        Supplier<WordGameAttemptRepository.Records> records = memo(() -> wordGames.records(userId));
        Supplier<Long> questDays = memo(() -> events.countKind(userId, XpKind.QUEST_BONUS));
        Supplier<Long> aiGoals = memo(() -> events.countKind(userId, XpKind.AI_GOAL) + events.countKind(userId, XpKind.AI_QUEST));
        Supplier<Long> aiQuests = memo(() -> events.countKind(userId, XpKind.AI_QUEST));
        Supplier<Long> bosses = memo(() -> events.countKind(userId, XpKind.BOSS));
        Supplier<Long> duelWins = memo(() -> events.countKind(userId, XpKind.DUEL_WIN));
        Supplier<Long> promotions = memo(() -> league.countByUserIdAndPreviousOutcome(userId, LeagueMember.Outcome.PROMOTED));
        Supplier<Long> shadow = memo(() -> events.countKind(userId, XpKind.SHADOWING));
        Supplier<Long> dictations = memo(() -> events.countKind(userId, XpKind.DICTATION));
        Supplier<Long> kanji = memo(() -> events.countKind(userId, XpKind.KANJI_WRITE));
        Supplier<Long> friendCount = memo(() -> friendships.countFriends(userId));
        return new Badge.Stats() {
            public long totalXp() { return totalXp; }
            public int longestStreak() { return longestStreak; }
            public long questDays() { return questDays.get(); }
            public int maxCombo() { var r = records.get(); return r == null || r.getMaxCombo() == null ? 0 : r.getMaxCombo(); }
            public int bestScore() { var r = records.get(); return r == null || r.getBestScore() == null ? 0 : r.getBestScore(); }
            public long aiGoals() { return aiGoals.get(); }
            public long aiQuests() { return aiQuests.get(); }
            public long bosses() { return bosses.get(); }
            public long duelWins() { return duelWins.get(); }
            public long promotions() { return promotions.get(); }
            // Journey badges are granted by the journey map itself.
            public boolean journeyHalf() { return false; }
            public boolean journeyEnd() { return false; }
            public long shadowLines() { return shadow.get(); }
            public long dictations() { return dictations.get(); }
            public long kanjiWritten() { return kanji.get(); }
            public long friends() { return friendCount.get(); }
        };
    }

    private static <T> Supplier<T> memo(Supplier<T> source) {
        return new Supplier<>() {
            private boolean done;
            private T value;

            @Override
            public T get() {
                if (!done) {
                    value = source.get();
                    done = true;
                }
                return value;
            }
        };
    }
}
