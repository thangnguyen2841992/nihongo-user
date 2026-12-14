package com.thang.nihongo_user.gamification;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.nihongo.security.InternalCredentials;
import com.thang.nihongo_user.repository.LearnerNameClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;

/**
 * Short public names ("Lan T.") of learners for leagues, duels and friends, cached for a while: names rarely change,
 * and a duel would otherwise ask user-service after every answer.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LearnerNames {
    private final LearnerNameClient client;
    private final InternalCredentials internal;
    private final Cache<String, String> cache = Caffeine.newBuilder()
            .maximumSize(20_000).expireAfterWrite(Duration.ofMinutes(30)).build();

    /** Names of the given learners; learners whose name is unknown are left out. */
    public Map<String, String> of(Collection<String> userIds) {
        Map<String, String> names = new HashMap<>();
        List<String> missing = new ArrayList<>();
        for (String id : new LinkedHashSet<>(userIds)) {
            if (id == null) continue;
            String cached = cache.getIfPresent(id);
            if (cached != null) names.put(id, cached);
            else missing.add(id);
        }
        if (missing.isEmpty()) return names;
        try {
            for (var name : client.displayNames(internal.value(), missing)) {
                if (name.userId() == null || name.displayName() == null) continue;
                cache.put(name.userId(), name.displayName());
                names.put(name.userId(), name.displayName());
            }
        } catch (RuntimeException unavailable) {
            // Rankings and duels still work without names.
            log.warn("Cannot read learner names: {}", unavailable.toString());
        }
        return names;
    }

    public String of(String userId, String fallback) {
        return of(List.of(userId)).getOrDefault(userId, fallback);
    }
}
