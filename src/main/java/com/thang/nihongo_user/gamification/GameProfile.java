package com.thang.nihongo_user.gamification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;

/** Game state of a learner that is not derived from other records: XP, coins, streak freezes, cosmetics. */
@Entity @Getter @Setter
@Table(name = "game_profile")
public class GameProfile {
    @Id @Column(name = "user_uuid", length = 36) private String userId;
    @Column(name = "total_xp", nullable = false) private long totalXp;
    /** Streak freezes held (at most {@link GamificationService#MAX_FREEZES}). */
    @Column(nullable = false) private int freezes;
    /** Day a freeze was last earned, so one streak milestone gives one freeze. */
    @Column(name = "freeze_earned_on") private LocalDate freezeEarnedOn;
    /** Coins to spend in the shop: one per XP earned (spending them never lowers XP or level). */
    @Column(nullable = false) private long coins;
    @Column(name = "equipped_frame", length = 32) private String equippedFrame;
    @Column(name = "equipped_title", length = 32) private String equippedTitle;
    /** Code other learners type to send a friend request; created on first use. */
    @Column(name = "friend_code", length = 8, unique = true) private String friendCode;
    /** E-mail from the learner's last sign-in token, for the weekly report and streak reminders. */
    @Column(length = 255) private String email;
}
