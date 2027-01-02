package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** The realm a learner has opened. Learners without a row are at the start of the first realm. */
@Entity @Getter @Setter
@Table(name = "game_cultivation")
public class Cultivation {
    /** ENTRANCE: an entrance test, which exists no more. */
    public enum Reason { START, TRIBULATION, ENTRANCE, DUNGEON, SECLUSION, TELEPORT }

    @Id @Column(name = "user_uuid", length = 36) private String userId;
    /** Position in {@link Realm}. */
    @Column(nullable = false) private int realm;
    /** Highest percent reached in this realm, so a stage is never lost when lessons are added or a course expires. */
    @Column(name = "best_percent", nullable = false) private int bestPercent;
    @Enumerated(EnumType.STRING)
    @Column(name = "reached_by", nullable = false, length = 16) private Reason reachedBy = Reason.START;
    @Column(name = "reached_at", nullable = false) private LocalDateTime reachedAt;
}
