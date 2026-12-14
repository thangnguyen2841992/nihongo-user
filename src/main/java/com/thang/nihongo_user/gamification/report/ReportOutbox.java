package com.thang.nihongo_user.gamification.report;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

/** Study emails waiting to be published to Kafka; same shape and semantics as {@code expense_outbox}. */
@Entity @Table(name = "game_report_outbox", indexes = @Index(name = "idx_game_report_outbox_due", columnList = "published_at,next_attempt_at"))
@Getter @Setter @NoArgsConstructor
public class ReportOutbox {
    /** The event id: derived from the learner and the week/day, so a report is queued at most once. */
    @Id @Column(length = 36) private String id;
    @Column(name = "user_id", nullable = false, length = 36) private String userId;
    @Lob @Column(nullable = false, columnDefinition = "TEXT") private String payload;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "published_at") private Instant publishedAt;
    @Column(name = "next_attempt_at", nullable = false) private Instant nextAttemptAt;
    @Column(nullable = false) private int attempts;
    @Column(name = "claimed_until") private Instant claimedUntil;
}
