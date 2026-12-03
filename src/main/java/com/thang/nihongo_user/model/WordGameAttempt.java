package com.thang.nihongo_user.model;

import com.thang.nihongo_user.service.WordGameService;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** One finished round of the timed word game (20 questions). The server grades and scores it. */
@Entity @Getter @Setter
@Table(name = "word_game_attempt",
        indexes = {@Index(name = "idx_word_game_owner_course", columnList = "user_uuid,course_id,game_mode,submitted_at"),
                @Index(name = "idx_word_game_ranking", columnList = "course_id,game_mode,submitted_at,user_uuid,score")})
public class WordGameAttempt {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "course_id", nullable = false) private Long courseId;
    /** Vocabulary deck id (VOCABULARY, KANJI) or grammar bank id (GRAMMAR) the questions came from. */
    @Column(name = "content_id", nullable = false, length = 40) private String contentId;
    @Enumerated(EnumType.STRING)
    @Column(name = "game_mode", nullable = false, length = 16) private WordGameService.Mode mode;
    @Column(nullable = false) private int total;
    @Column(nullable = false) private int correct;
    @Column(nullable = false) private int score;
    @Column(name = "max_combo", nullable = false) private int maxCombo;
    @Column(name = "average_ms", nullable = false) private int averageMs;
    @Column(name = "submitted_at", nullable = false) private LocalDateTime submittedAt;
}
