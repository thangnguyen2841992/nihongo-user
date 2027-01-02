package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Levels whose lessons wait for a realm: N3 opens at Trúc Cơ, which newcomers reach through the dungeon
 * ("phó bản Luyện Khí"). Whether the learner has the course at all is checked elsewhere.
 */
@Component
@RequiredArgsConstructor
public class CourseGate {
    private static final Map<Long, Realm> ENTRY = Map.of(3L, Realm.TRUC_CO);

    private final CultivationRepository rows;

    /** The realm the level's lessons wait for, or null when they are always open. */
    public static Realm entry(Long levelId) {
        return levelId == null ? null : ENTRY.get(levelId);
    }

    public boolean open(String userId, Long levelId) {
        Realm entry = entry(levelId);
        return entry == null || rows.findById(userId).map(Cultivation::getRealm).orElse(0) >= entry.ordinal();
    }

    /** What a learner below the entry realm is told. */
    public static String closed(Long levelId) {
        return "Cần cảnh giới " + entry(levelId).title() + " để vào học khóa này. Hãy vượt phó bản Luyện Khí trước.";
    }
}
