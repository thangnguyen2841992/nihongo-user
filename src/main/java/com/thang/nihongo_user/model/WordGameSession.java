package com.thang.nihongo_user.model;

import com.thang.nihongo_user.service.WordGameService;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/**
 * One round being played. The questions with their answers stay here on the server; the browser gets one question at
 * a time, and the server times each answer from the moment it sent the question.
 */
@Entity @Getter @Setter
@Table(name = "word_game_session", indexes = @Index(name = "idx_word_game_session_owner", columnList = "user_uuid,created_at"))
public class WordGameSession {
    @Id @Column(length = 36) private String id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "course_id", nullable = false) private Long courseId;
    @Enumerated(EnumType.STRING)
    @Column(name = "game_mode", nullable = false, length = 16) private WordGameService.Mode mode;
    @Column(name = "content_id", nullable = false, length = 40) private String contentId;
    /** Questions of the round (with answers) as JSON. */
    @Lob @Column(name = "questions_json", nullable = false, columnDefinition = "MEDIUMTEXT") private String questions;
    /** Graded answers so far as JSON. */
    @Lob @Column(name = "answers_json", nullable = false, columnDefinition = "MEDIUMTEXT") private String answers = "[]";
    /** Index of the question being asked (or next to ask). */
    @Column(nullable = false) private int position;
    /** Server time (epoch ms) the current question was sent; null until it is sent. */
    @Column(name = "shown_at") private Long shownAt;
    @Column(nullable = false) private int score;
    @Column(nullable = false) private int streak;
    @Column(name = "max_combo", nullable = false) private int maxCombo;
    @Column(nullable = false) private int correct;
    @Column(name = "total_ms", nullable = false) private long totalMs;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "finished_at") private LocalDateTime finishedAt;
    @Column(name = "attempt_id") private Long attemptId;
}
