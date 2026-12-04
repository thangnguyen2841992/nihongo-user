package com.thang.nihongo_user.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** One finished flashcard round of a lesson: how many cards the learner remembered the first time they saw them. */
@Entity @Getter @Setter
@Table(name = "flashcard_attempt",
        indexes = @Index(name = "idx_flashcard_owner_course", columnList = "user_uuid,course_id,unit_number,submitted_at"))
public class FlashcardAttempt {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "course_id", nullable = false) private Long courseId;
    @Column(name = "deck_id", nullable = false, length = 40) private String deckId;
    @Column(name = "unit_number", nullable = false) private int unit;
    @Column(nullable = false) private int total;
    @Column(nullable = false) private int remembered;
    /** remembered * 100 / total, rounded down. */
    @Column(nullable = false) private int percent;
    @Column(name = "submitted_at", nullable = false) private LocalDateTime submittedAt;
}
