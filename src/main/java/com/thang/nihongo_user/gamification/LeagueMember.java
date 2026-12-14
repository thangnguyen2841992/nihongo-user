package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A learner's place in one week's league: a tier (Đồng → Kim cương) and a group of up to
 * {@link LeagueService#GROUP_SIZE} learners of that tier, ranked by the XP each earns during the week.
 */
@Entity @Getter @Setter
@Table(name = "game_league_member",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_league_week_user", columnNames = {"week_start", "user_uuid"}),
        indexes = @Index(name = "idx_game_league_group", columnList = "week_start,tier,group_no"))
public class LeagueMember {
    public enum Outcome { NEW, PROMOTED, STAYED, DEMOTED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "week_start", nullable = false) private LocalDate weekStart;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(nullable = false) private int tier;
    @Column(name = "group_no", nullable = false) private int groupNo;
    /** How last week ended for this learner, which decided this week's tier. */
    @Enumerated(EnumType.STRING)
    @Column(name = "previous_outcome", nullable = false, length = 16) private Outcome previousOutcome = Outcome.NEW;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
}
