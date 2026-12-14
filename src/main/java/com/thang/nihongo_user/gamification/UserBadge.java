package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** A badge a learner has earned; badges are never taken back. */
@Entity @Getter @Setter
@Table(name = "game_badge",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_badge", columnNames = {"user_uuid", "badge_code"}))
public class UserBadge {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Enumerated(EnumType.STRING)
    @Column(name = "badge_code", nullable = false, length = 32) private Badge badge;
    @Column(name = "earned_at", nullable = false) private LocalDateTime earnedAt;
    /** False until the learner has been shown the badge once. */
    @Column(nullable = false) private boolean seen;
}
