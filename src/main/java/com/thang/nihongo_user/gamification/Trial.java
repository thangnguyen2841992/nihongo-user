package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One cultivation test. The questions, their answers and the clock stay on the server. */
@Entity @Getter @Setter
@Table(name = "game_trial", indexes = @Index(name = "idx_game_trial_user", columnList = "user_uuid,trial_type,trial_day"))
public class Trial {
    /** TRIBULATION: opens the next realm; DUNGEON: "phó bản Luyện Khí", the same test for learners without N5 study. */
    /** STAGE_…: the tests into the middle and late stage of the learner's own realm ({@code target} is that realm). */
    /** SECLUSION: "bế quan", after the last island of the N3 sea; opens that level's realm and adds to its study. */
    /** TELEPORT: the old teleport array, the same kind of test after the last stop of N4; it also opens the way to N3. */
    /** ISLAND: the battle with the beast of an island of N3 or a stop of N4; opens no realm ({@code target} is the beast's number). */
    /** PLACEMENT: the old entrance test; only its rows are left. */
    /** VOID_PALACE: the weekend's climb in the Star Sea; opens no realm ({@code target} is the learner's own). */
    public enum Type { PLACEMENT, TRIBULATION, STAGE_MIDDLE, STAGE_LATE, VOID_PALACE, DUNGEON, SECLUSION, ISLAND, TELEPORT }

    @Id @Column(length = 36) private String id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Enumerated(EnumType.STRING)
    @Column(name = "trial_type", nullable = false, length = 16) private Type type;
    /** Position in {@link Realm} of the realm this test opens; the number of the beast in an ISLAND battle. */
    @Column(name = "target_realm", nullable = false) private int target;
    @Lob @Column(name = "questions_json", nullable = false, columnDefinition = "MEDIUMTEXT") private String questions;
    @Lob @Column(name = "answers_json", nullable = false, columnDefinition = "MEDIUMTEXT") private String answers = "[]";
    /** Day it was started (Vietnam time). */
    @Column(name = "trial_day", nullable = false) private LocalDate day;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    /** Epoch milliseconds after which the rest counts as wrong. */
    @Column(nullable = false) private long deadline;
    /** Epoch milliseconds when the current question was first sent; null before. */
    @Column(name = "shown_at") private Long shownAt;
    @Column(name = "finished_at") private LocalDateTime finishedAt;
    /** Null until finished. */
    private Boolean passed;
    /** Realm that a passed seclusion opened ({@link Realm} position), or that an old entrance test did; null when none. */
    private Integer placed;
}
