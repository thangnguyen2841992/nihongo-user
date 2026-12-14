package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;

/** Records XP: one event per source key, and the learner's running total. */
@Slf4j
@Service
@RequiredArgsConstructor
public class XpLedger {
    private final XpEventRepository events;
    private final GameProfileRepository profiles;
    private final TodayCache cache;

    /**
     * Adds the reward unless its source key was already rewarded; returns whether it was added. Runs in the caller's
     * transaction; the learner's profile row is locked so totals stay exact.
     */
    @Transactional
    public boolean award(GameEvents.XpEarned earned) {
        if (earned.xp() < 0 || earned.sourceKey().length() > 100) throw new IllegalArgumentException("Invalid XP reward");
        GameProfile profile = profile(earned.userId());
        if (events.existsByUserIdAndSourceKey(earned.userId(), earned.sourceKey())) return false;
        // Seasonal events double every reward (freezes give none).
        int xp = earned.kind() == XpKind.FREEZE ? 0 : earned.xp() * SeasonalEvents.multiplier(earned.day());
        var event = new XpEvent();
        event.setUserId(earned.userId());
        event.setSourceKey(earned.sourceKey());
        event.setKind(earned.kind());
        event.setXp(xp);
        event.setActivityDate(earned.day());
        event.setCreatedAt(LocalDateTime.now());
        events.save(event);
        profile.setTotalXp(profile.getTotalXp() + xp);
        profile.setCoins(profile.getCoins() + xp);
        cache.evict(earned.userId());
        return true;
    }

    /** The learner's profile, created on first use, locked for this transaction. */
    @Transactional
    public GameProfile profile(String userId) {
        return profiles.lock(userId).orElseGet(() -> {
            var created = new GameProfile();
            created.setUserId(userId);
            try {
                profiles.saveAndFlush(created);
            } catch (DataIntegrityViolationException createdMeanwhile) {
                // Another request created it first; fall through to lock that row.
            }
            return profiles.lock(userId).orElseThrow();
        });
    }

    /** Records rewards published by other features once their transaction has committed. */
    @Component
    @RequiredArgsConstructor
    public static class Listener {
        private final XpLedger ledger;
        private final RewardTransaction transaction;

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
        public void on(GameEvents.XpEarned earned) {
            try {
                transaction.run(() -> ledger.award(earned));
            } catch (RuntimeException failed) {
                // A reward must never break the action that earned it (e.g. the same reward recorded twice at once).
                log.warn("Cannot record XP {} for {}: {}", earned.sourceKey(), earned.userId(), failed.toString());
            }
        }
    }

    /** A new transaction for one reward, separate from the (already committed) transaction of the action. */
    @Component
    public static class RewardTransaction {
        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void run(Runnable work) {
            work.run();
        }
    }
}
