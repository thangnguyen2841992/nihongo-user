package com.thang.nihongo_user.gamification.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nihongo.events.StudyReportEvent;
import com.thang.nihongo_user.gamification.*;
import com.thang.nihongo_user.model.StudyPreference;
import com.thang.nihongo_user.repository.StudyPreferenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Builds study e-mails and queues them in the outbox:
 * <ul>
 *   <li>Weekly report (Monday): XP of last week and the week before, days studied, quests, bosses, streak, league.</li>
 *   <li>Streak reminder (evening): learners who studied yesterday but not yet today, with a streak of at least
 *   {@link #STREAK_REMINDER_MIN} days.</li>
 * </ul>
 * Only learners with a known e-mail (from their sign-in token) and reminders turned on in their study goals get them.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudyReportService {
    public static final int STREAK_REMINDER_MIN = 3;
    /** Upper bound per run, so one run never takes too long. */
    static final int MAX_PER_RUN = 5000;

    public record Queued() {}

    private final XpEventRepository events;
    private final GameProfileRepository profiles;
    private final StudyPreferenceRepository preferences;
    private final LeagueMemberRepository leagues;
    private final GamificationService game;
    private final ReportOutboxRepository outbox;
    private final ObjectMapper json;
    private final ApplicationEventPublisher publisher;
    private final PlatformTransactionManager transactionManager;
    Clock clock = Clock.systemDefaultZone();

    /** Reports of last week for every learner who studied in it; returns how many were queued. */
    public int queueWeeklyReports() {
        LocalDate today = LocalDate.now(clock);
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
        List<String> users = events.activeUsers(week, week.plusDays(7), XpKind.FREEZE);
        int queued = 0;
        for (String userId : users.subList(0, Math.min(MAX_PER_RUN, users.size()))) {
            try {
                if (queueWeekly(userId, week, today)) queued++;
            } catch (RuntimeException e) {
                log.warn("Cannot build the weekly report of {}: {}", userId, e.toString());
            }
        }
        return queued;
    }

    /** Reminders for learners whose streak ends tonight unless they study; returns how many were queued. */
    public int queueStreakReminders() {
        LocalDate today = LocalDate.now(clock);
        Set<String> yesterday = new LinkedHashSet<>(events.activeUsers(today.minusDays(1), today, XpKind.FREEZE));
        yesterday.removeAll(events.activeUsers(today, today.plusDays(1), XpKind.FREEZE));
        int queued = 0;
        for (String userId : yesterday) {
            if (queued >= MAX_PER_RUN) break;
            try {
                if (queueStreak(userId, today)) queued++;
            } catch (RuntimeException e) {
                log.warn("Cannot build the streak reminder of {}: {}", userId, e.toString());
            }
        }
        return queued;
    }

    boolean queueWeekly(String userId, LocalDate week, LocalDate today) {
        String id = id("weekly:" + userId + ":" + week);
        var recipient = recipient(userId, id);
        if (recipient == null) return false;
        long weekXp = events.xpBetween(userId, week, week.plusDays(7));
        long previousXp = events.xpBetween(userId, week.minusWeeks(1), week);
        int days = (int) events.activeDays(userId, week, week.plusDays(7), XpKind.FREEZE);
        int quests = (int) events.countKindBetween(userId, XpKind.QUEST_BONUS, week, week.plusDays(7));
        int bosses = (int) events.countKindBetween(userId, XpKind.BOSS, week, week.plusDays(7));
        int[] streaks = game.streaks(userId, today);
        String league = leagues.findByWeekStartAndUserId(week, userId)
                .map(m -> LeagueService.TIERS.get(m.getTier())).orElse(null);
        return save(new StudyReportEvent(1, id, StudyReportEvent.WEEKLY_REPORT, userId, recipient.getEmail(), week.toString(),
                weekXp, previousXp, days, quests, bosses, streaks[0], streaks[1], recipient.getFreezes(),
                GamificationService.level(recipient.getTotalXp()), recipient.getTotalXp(), league, Instant.now(clock).toString()));
    }

    boolean queueStreak(String userId, LocalDate today) {
        String id = id("streak:" + userId + ":" + today);
        var recipient = recipient(userId, id);
        if (recipient == null) return false;
        int[] streaks = game.streaks(userId, today);
        if (streaks[0] < STREAK_REMINDER_MIN) return false;
        return save(new StudyReportEvent(1, id, StudyReportEvent.STREAK_RISK, userId, recipient.getEmail(), null,
                0, 0, 0, 0, 0, streaks[0], streaks[1], recipient.getFreezes(),
                GamificationService.level(recipient.getTotalXp()), recipient.getTotalXp(), null, Instant.now(clock).toString()));
    }

    /** The learner's profile when an e-mail may be sent to them and this one was not queued yet; otherwise null. */
    private GameProfile recipient(String userId, String id) {
        if (outbox.existsById(id)) return null;
        var profile = profiles.findById(userId).orElse(null);
        if (profile == null || profile.getEmail() == null) return null;
        boolean wanted = preferences.findById(userId).map(StudyPreference::isRemindersEnabled).orElse(true);
        return wanted ? profile : null;
    }

    private boolean save(StudyReportEvent event) {
        String payload;
        try {
            payload = json.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot write the study report", e);
        }
        Boolean saved = new TransactionTemplate(transactionManager).execute(status -> {
            if (outbox.existsById(event.eventId())) return false;
            var row = new ReportOutbox();
            Instant now = Instant.now(clock);
            row.setId(event.eventId());
            row.setUserId(event.userId());
            row.setPayload(payload);
            row.setCreatedAt(now);
            row.setNextAttemptAt(now);
            outbox.save(row);
            publisher.publishEvent(new Queued());
            return true;
        });
        return Boolean.TRUE.equals(saved);
    }

    /** Deterministic event id, so the same report is never queued twice (even by two instances). */
    static String id(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
