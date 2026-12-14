package com.thang.nihongo_user.gamification;

import org.springframework.context.ApplicationEventPublisher;
import java.time.LocalDate;

/**
 * How other features reward XP without depending on the game tables: they publish {@link XpEarned}, and
 * {@link XpLedger} records it after their transaction commits. A failed or repeated reward never affects the action
 * that earned it.
 */
public final class GameEvents {
    private GameEvents() {}

    /** XP earned by {@code userId}; {@code sourceKey} makes the reward happen at most once. */
    public record XpEarned(String userId, String sourceKey, XpKind kind, int xp, LocalDate day) {}

    /** Publishes a reward when a publisher is available (null in unit tests that build services by hand). */
    public static void award(ApplicationEventPublisher publisher, String userId, String sourceKey, XpKind kind, int xp,
                             LocalDate day) {
        if (publisher == null || userId == null || sourceKey == null) return;
        publisher.publishEvent(new XpEarned(userId, sourceKey, kind, xp, day));
    }
}
