package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Weekly leagues. Every week (Monday to Sunday) each active learner is put in a group of up to {@link #GROUP_SIZE}
 * learners of the same tier, ranked by XP earned that week. At the end of the week the top {@link #PROMOTE} of a
 * group move up a tier and the bottom {@link #DEMOTE} move down (only in groups big enough, and never below the first
 * tier); the others stay. The result is worked out when the learner joins the next week's league, which happens
 * the first time the app loads in that week.
 */
@Service
@RequiredArgsConstructor
public class LeagueService {
    public static final int GROUP_SIZE = 20;
    public static final int PROMOTE = 5;
    public static final int DEMOTE = 5;
    /** Demotion only applies when a group has more than this many members. */
    public static final int DEMOTE_MIN_GROUP = 10;
    public static final List<String> TIERS = List.of("Đồng", "Bạc", "Vàng", "Bạch kim", "Kim cương");
    static final List<String> TIER_ICONS = List.of("bi-shield", "bi-shield-shaded", "bi-shield-fill", "bi-shield-fill-check", "bi-gem");

    public enum Zone { PROMOTE, STAY, DEMOTE }

    public record Entry(int rank, String displayName, long xp, boolean me, Zone zone, String title, String frame) {}
    public record Board(LocalDate weekStart, LocalDate weekEnd, int daysLeft, int tier, String tierName, String tierIcon,
                        List<String> tiers, LeagueMember.Outcome previousOutcome, List<Entry> entries, Entry me,
                        int promote, int demote) {}

    private final LeagueMemberRepository members;
    private final XpEventRepository events;
    private final LearnerNames names;
    private final GameProfileRepository profiles;
    Clock clock = Clock.systemDefaultZone();

    /** The learner's place in this week's league, created (with last week's result applied) on first call. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public LeagueMember join(String userId) {
        LocalDate week = weekStart();
        var existing = members.findByWeekStartAndUserId(week, userId);
        if (existing.isPresent()) return existing.get();
        var previous = members.findFirstByUserIdAndWeekStartBeforeOrderByWeekStartDesc(userId, week);
        int tier = 0;
        LeagueMember.Outcome outcome = LeagueMember.Outcome.NEW;
        if (previous.isPresent()) {
            var last = previous.get();
            outcome = outcome(last);
            tier = Math.max(0, Math.min(TIERS.size() - 1, last.getTier() + switch (outcome) {
                case PROMOTED -> 1;
                case DEMOTED -> -1;
                default -> 0;
            }));
        }
        Integer lastGroup = members.lastGroup(week, tier);
        int group = lastGroup == null ? 0 : lastGroup;
        if (lastGroup != null && members.findByWeekStartAndTierAndGroupNo(week, tier, group).size() >= GROUP_SIZE) group++;
        var member = new LeagueMember();
        member.setWeekStart(week);
        member.setUserId(userId);
        member.setTier(tier);
        member.setGroupNo(group);
        member.setPreviousOutcome(outcome);
        member.setCreatedAt(LocalDateTime.now(clock));
        try {
            return members.saveAndFlush(member);
        } catch (DataIntegrityViolationException joinedMeanwhile) {
            return members.findByWeekStartAndUserId(week, userId).orElseThrow(() -> joinedMeanwhile);
        }
    }

    @Transactional
    public Board board(String userId) {
        var me = join(userId);
        LocalDate week = me.getWeekStart();
        var ranked = ranking(me);
        Map<String, String> display = names.of(ranked.stream().map(Map.Entry::getKey).filter(id -> !id.equals(userId)).toList());
        Map<String, GameProfile> looks = new HashMap<>();
        for (var p : profiles.findByUserIdIn(ranked.stream().map(Map.Entry::getKey).toList())) looks.put(p.getUserId(), p);
        List<Entry> entries = new ArrayList<>();
        Entry mine = null;
        int rank = 0;
        long previous = Long.MIN_VALUE;
        for (int i = 0; i < ranked.size(); i++) {
            var row = ranked.get(i);
            if (row.getValue() != previous) rank = i + 1;
            previous = row.getValue();
            boolean isMe = row.getKey().equals(userId);
            var look = looks.get(row.getKey());
            var entry = new Entry(rank, isMe ? "Bạn" : display.getOrDefault(row.getKey(), "Học viên"), row.getValue(), isMe,
                    zone(me.getTier(), i, ranked.size(), row.getValue()),
                    look == null ? null : Cosmetic.titleOf(look.getEquippedTitle()), look == null ? null : look.getEquippedFrame());
            entries.add(entry);
            if (isMe) mine = entry;
        }
        int daysLeft = (int) ChronoUnit.DAYS.between(LocalDate.now(clock), week.plusDays(7));
        return new Board(week, week.plusDays(6), daysLeft, me.getTier(), TIERS.get(me.getTier()), TIER_ICONS.get(me.getTier()),
                TIERS, me.getPreviousOutcome(), entries, mine, PROMOTE, DEMOTE);
    }

    /** Members of the learner's group with their XP of that week, most XP first (ties by id, so the order is stable). */
    List<Map.Entry<String, Long>> ranking(LeagueMember member) {
        var group = members.findByWeekStartAndTierAndGroupNo(member.getWeekStart(), member.getTier(), member.getGroupNo());
        Map<String, Long> xp = new HashMap<>();
        for (var m : group) xp.put(m.getUserId(), 0L);
        if (!xp.isEmpty())
            for (var row : events.xpOf(xp.keySet(), member.getWeekStart(), member.getWeekStart().plusDays(7)))
                xp.put(row.getUserId(), row.getXp());
        List<Map.Entry<String, Long>> ranked = new ArrayList<>(xp.entrySet());
        ranked.sort(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        return ranked;
    }

    /** Where position {@code index} (0-based) of a group of {@code size} ends up. Learners without XP never go up. */
    static Zone zone(int tier, int index, int size, long xp) {
        if (tier < TIERS.size() - 1 && index < PROMOTE && xp > 0) return Zone.PROMOTE;
        if (tier > 0 && size > DEMOTE_MIN_GROUP && index >= size - DEMOTE) return Zone.DEMOTE;
        return Zone.STAY;
    }

    /** How a finished week ended for this member. */
    LeagueMember.Outcome outcome(LeagueMember member) {
        var ranked = ranking(member);
        for (int i = 0; i < ranked.size(); i++) {
            if (!ranked.get(i).getKey().equals(member.getUserId())) continue;
            return switch (zone(member.getTier(), i, ranked.size(), ranked.get(i).getValue())) {
                case PROMOTE -> LeagueMember.Outcome.PROMOTED;
                case DEMOTE -> LeagueMember.Outcome.DEMOTED;
                case STAY -> LeagueMember.Outcome.STAYED;
            };
        }
        return LeagueMember.Outcome.STAYED;
    }

    LocalDate weekStart() {
        return LocalDate.now(clock).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
