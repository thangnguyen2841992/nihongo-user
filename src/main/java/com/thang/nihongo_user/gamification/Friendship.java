package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** A friend request (PENDING) or a friendship (ACCEPTED) between two learners. */
@Entity @Getter @Setter
@Table(name = "game_friendship",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_friendship", columnNames = {"requester_uuid", "addressee_uuid"}),
        indexes = {@Index(name = "idx_game_friendship_addressee", columnList = "addressee_uuid,status")})
public class Friendship {
    public enum Status { PENDING, ACCEPTED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "requester_uuid", nullable = false, length = 36) private String requester;
    @Column(name = "addressee_uuid", nullable = false, length = 36) private String addressee;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16) private Status status = Status.PENDING;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "accepted_at") private LocalDateTime acceptedAt;

    public String other(String userId) {
        return requester.equals(userId) ? addressee : requester;
    }
}
