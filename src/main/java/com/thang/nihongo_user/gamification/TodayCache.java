package com.thang.nihongo_user.gamification;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;

/**
 * Last computed "today" status of each learner. The navbar asks for it on every page; computing it reads streak
 * history, quests and badges. Anything that changes it (XP, badges seen, purchases) evicts the learner's entry.
 */
@Component
public class TodayCache {
    private final Cache<String, GamificationService.Today> cache = Caffeine.newBuilder()
            .maximumSize(20_000).expireAfterWrite(Duration.ofMinutes(2)).build();

    GamificationService.Today get(String userId, LocalDate day) {
        return cache.getIfPresent(key(userId, day));
    }

    void put(String userId, LocalDate day, GamificationService.Today today) {
        cache.put(key(userId, day), today);
    }

    public void evict(String userId) {
        cache.asMap().keySet().removeIf(key -> key.startsWith(userId + "|"));
    }

    private static String key(String userId, LocalDate day) {
        return userId + "|" + day;
    }
}
