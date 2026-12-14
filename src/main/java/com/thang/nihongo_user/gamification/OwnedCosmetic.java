package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** A shop item a learner bought. */
@Entity @Getter @Setter
@Table(name = "game_cosmetic",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_cosmetic", columnNames = {"user_uuid", "item_code"}))
public class OwnedCosmetic {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Enumerated(EnumType.STRING)
    @Column(name = "item_code", nullable = false, length = 32) private Cosmetic item;
    @Column(nullable = false) private int price;
    @Column(name = "purchased_at", nullable = false) private LocalDateTime purchasedAt;
}
