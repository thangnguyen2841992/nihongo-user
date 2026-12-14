package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.service.WordGameService;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/**
 * A 1-vs-1 duel: two learners of the same course answer the same questions; the server times and grades every
 * answer. The creator shares a short code; the second player joins with it.
 */
@Entity @Getter @Setter
@Table(name = "game_duel",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_duel_code", columnNames = "code"),
        indexes = {@Index(name = "idx_game_duel_creator", columnList = "creator_uuid,created_at"),
                @Index(name = "idx_game_duel_opponent", columnList = "opponent_uuid,created_at"),
                @Index(name = "idx_game_duel_invited", columnList = "invited_uuid,status")})
public class Duel {
    public enum Status { WAITING, PLAYING, FINISHED, EXPIRED }

    @Id @Column(length = 36) private String id;
    /** Join code, unique while the duel waits; cleared afterwards so codes can be reused. */
    @Column(length = 8) private String code;
    @Column(name = "course_id", nullable = false) private Long courseId;
    @Enumerated(EnumType.STRING)
    @Column(name = "game_mode", nullable = false, length = 16) private WordGameService.Mode mode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16) private Status status = Status.WAITING;
    @Lob @Column(name = "questions_json", nullable = false, columnDefinition = "MEDIUMTEXT") private String questions;

    @Column(name = "creator_uuid", nullable = false, length = 36) private String creator;
    @Column(name = "creator_position", nullable = false) private int creatorPosition;
    @Column(name = "creator_shown_at") private Long creatorShownAt;
    @Column(name = "creator_score", nullable = false) private int creatorScore;
    @Column(name = "creator_correct", nullable = false) private int creatorCorrect;

    /** Friend invited to this duel (only they may join), or null for anyone with the code. */
    @Column(name = "invited_uuid", length = 36) private String invited;
    @Column(name = "opponent_uuid", length = 36) private String opponent;
    @Column(name = "opponent_position", nullable = false) private int opponentPosition;
    @Column(name = "opponent_shown_at") private Long opponentShownAt;
    @Column(name = "opponent_score", nullable = false) private int opponentScore;
    @Column(name = "opponent_correct", nullable = false) private int opponentCorrect;

    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    /** Server time (epoch ms) when the first question opens, a short countdown after the opponent joined. */
    @Column(name = "starts_at") private Long startsAt;
    @Column(name = "finished_at") private LocalDateTime finishedAt;
    /** Winner's id; null for a draw or an unfinished duel. */
    @Column(name = "winner_uuid", length = 36) private String winner;
}
