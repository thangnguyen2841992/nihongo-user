package com.thang.nihongo_user.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** One role-play conversation between a learner and the AI. */
@Entity @Getter @Setter
@Table(name = "ai_conversation", indexes = @Index(name = "idx_ai_conversation_owner", columnList = "user_uuid,created_at"))
public class AiConversation {
    public static final String ACTIVE = "ACTIVE";
    public static final String FINISHED = "FINISHED";

    @Id @Column(length = 36) private String id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "course_id", nullable = false) private Long courseId;
    @Column(nullable = false, length = 32) private String scenario;
    /** Focus lesson of the course, or null for none. */
    private Integer unit;
    @Column(name = "unit_name", length = 255) private String unitName;
    @Column(nullable = false, length = 8) private String level;
    @Column(nullable = false, length = 16) private String status = ACTIVE;
    @Column(name = "learner_turns", nullable = false) private int learnerTurns;
    @Column(name = "hint_count", nullable = false) private int hintCount;
    @Column(name = "goal_reached", nullable = false) private boolean goalReached;
    /** End-of-conversation review as JSON; null until finished with at least one learner message. */
    @Lob @Column(name = "summary_json", columnDefinition = "MEDIUMTEXT") private String summary;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt;
}
