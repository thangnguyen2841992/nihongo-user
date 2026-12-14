package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One reward of experience points. The source key names what earned it ("wordgame:12", "card:5:2026-12-11"), so the
 * same action is never rewarded twice. Days with an event also count toward the study streak; a streak freeze is
 * stored as an event of 0 XP on the day it covers.
 */
@Entity @Getter @Setter
@Table(name = "game_xp_event",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_xp_source", columnNames = {"user_uuid", "source_key"}),
        indexes = {@Index(name = "idx_game_xp_user_day", columnList = "user_uuid,activity_date"),
                @Index(name = "idx_game_xp_day", columnList = "activity_date,user_uuid")})
public class XpEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "source_key", nullable = false, length = 100) private String sourceKey;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24) private XpKind kind;
    @Column(nullable = false) private int xp;
    @Column(name = "activity_date", nullable = false) private LocalDate activityDate;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
}
