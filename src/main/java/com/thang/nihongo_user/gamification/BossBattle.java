package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** The weekly boss of one learner: each wrong answer the learner fixes during the week takes one hit point. */
@Entity @Getter @Setter
@Table(name = "game_boss_battle",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_boss_week", columnNames = {"user_uuid", "week_start"}))
public class BossBattle {
    public enum Status { ACTIVE, DEFEATED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "week_start", nullable = false) private LocalDate weekStart;
    @Column(name = "max_hp", nullable = false) private int maxHp;
    @Column(nullable = false) private int damage;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16) private Status status = Status.ACTIVE;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "defeated_at") private LocalDateTime defeatedAt;
}
