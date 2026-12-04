package com.thang.nihongo_user.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** One line of a conversation: the AI's line (with its Vietnamese translation) or the learner's (with feedback). */
@Entity @Getter @Setter
@Table(name = "ai_conversation_turn",
        uniqueConstraints = @UniqueConstraint(name = "uk_ai_conversation_turn_seq", columnNames = {"conversation_id", "seq"}),
        indexes = @Index(name = "idx_ai_conversation_turn_usage", columnList = "user_uuid,role,created_at"))
public class AiConversationTurn {
    public static final String AI = "AI";
    public static final String LEARNER = "LEARNER";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "conversation_id", nullable = false, length = 36) private String conversationId;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(nullable = false) private int seq;
    @Column(nullable = false, length = 8) private String role;
    @Column(nullable = false, length = 1000) private String text;
    @Column(length = 1000) private String translation;
    /** Correction of a learner line as JSON. */
    @Lob @Column(name = "feedback_json", columnDefinition = "MEDIUMTEXT") private String feedback;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
}
