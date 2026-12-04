package com.thang.nihongo_user.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** One composition the learner wrote, with the AI's correction. */
@Entity @Getter @Setter
@Table(name = "writing_submission", indexes = {
        @Index(name = "idx_writing_submission_owner", columnList = "user_uuid,created_at"),
        @Index(name = "idx_writing_submission_course", columnList = "user_uuid,course_id,created_at")})
public class WritingSubmission {
    @Id @Column(length = 36) private String id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "course_id", nullable = false) private Long courseId;
    @Column(name = "topic_id", nullable = false, length = 32) private String topicId;
    /** The topic as shown to the learner (the catalog title or the learner's own topic). */
    @Column(name = "topic_title", nullable = false, length = 200) private String topicTitle;
    private Integer unit;
    @Column(name = "unit_name", length = 255) private String unitName;
    @Column(nullable = false, length = 8) private String level;
    /** Grammar patterns the learner chose to use, joined with a line break. */
    @Column(length = 1000) private String patterns;
    @Column(nullable = false, length = 2000) private String text;
    @Column(nullable = false) private int score;
    @Lob @Column(name = "result_json", nullable = false, columnDefinition = "MEDIUMTEXT") private String result;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
}
