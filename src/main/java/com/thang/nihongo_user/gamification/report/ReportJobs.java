package com.thang.nihongo_user.gamification.report;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import java.time.Duration;
import java.time.Instant;

/**
 * Schedules of study emails (Vietnam time): the weekly report on Monday morning, the streak reminder in the evening,
 * and the outbox publisher. Several instances may run them: report ids are deterministic, so each email is queued
 * once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "study.reports.enabled", havingValue = "true", matchIfMissing = true)
public class ReportJobs {
    private final StudyReportService reports;
    private final ReportOutboxPublisher publisher;
    private final ReportOutboxRepository outbox;
    @Value("${study.events.max-idle-ms:60000}") private long maxIdleMs = 60_000;
    private volatile long idleUntil;
    private volatile boolean woken;

    @TransactionalEventListener(fallbackExecution = true)
    public void queued(StudyReportService.Queued event) { woken = true; }

    @Scheduled(cron = "${study.reports.weekly-cron:0 5 8 * * MON}", zone = "Asia/Ho_Chi_Minh")
    public void weekly() {
        try {
            log.info("Queued {} weekly study reports", reports.queueWeeklyReports());
        } catch (RuntimeException e) {
            log.warn("Weekly study reports failed: {}", e.toString());
        }
    }

    @Scheduled(cron = "${study.reports.streak-cron:0 30 19 * * *}", zone = "Asia/Ho_Chi_Minh")
    public void streakReminders() {
        try {
            log.info("Queued {} streak reminders", reports.queueStreakReminders());
        } catch (RuntimeException e) {
            log.warn("Streak reminders failed: {}", e.toString());
        }
    }

    @Scheduled(fixedDelayString = "${study.events.publish-delay-ms:2000}")
    public void publish() {
        if (!woken && System.currentTimeMillis() < idleUntil) return;
        woken = false;
        try {
            for (int i = 0; i < 50 && !Thread.currentThread().isInterrupted(); i++) {
                if (!publisher.publishNext()) {
                    Instant next = outbox.nextAttemptAt();
                    long idle = next == null ? maxIdleMs
                            : Math.max(0, Math.min(maxIdleMs, Duration.between(Instant.now(), next).toMillis()));
                    idleUntil = System.currentTimeMillis() + idle;
                    return;
                }
            }
        } catch (RuntimeException e) {
            log.warn("Study report outbox unavailable; retrying on next scheduled run");
        }
    }

    @Scheduled(initialDelayString = "${study.events.cleanup-initial-delay-ms:900000}", fixedDelayString = "${study.events.cleanup-delay-ms:86400000}")
    public void cleanup() {
        try {
            outbox.removePublishedBefore(Instant.now().minus(Duration.ofDays(30)));
        } catch (RuntimeException e) {
            log.warn("Study report outbox cleanup unavailable");
        }
    }
}
