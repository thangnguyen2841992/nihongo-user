package com.thang.nihongo_user.gamification;

import com.thang.nihongo_user.repository.*;
import com.thang.nihongo_user.service.CourseProgressService;
import com.thang.nihongo_user.service.VocabularyDeckService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * How much of a JLPT level the learner has studied, from the records study already leaves: finished lessons, exercise
 * scores, AI conversations and shadowing; in N3 also the seclusion ("bế quan") at the end of its star sea, on top of the
 * rest. Repeating the same lesson or sentence adds nothing.
 */
@Service
@RequiredArgsConstructor
public class CultivationMeter {
    /** A level with fewer lessons than this has no usable textbook yet: one lesson would fill half the realm. */
    public static final int MIN_LESSONS = 10;
    public static final int GOOD_SCORE = 80;
    public static final int CONVERSATIONS = 15;
    public static final int CONVERSATION_TURNS = 5;
    public static final int SHADOWING_LINES = 150;
    /** With every lesson and exercise done, it fills N3 to {@link Realm#PERFECT} percent. */
    public static final int CLOSING_BONUS = 20;

    /** NO_COURSE: no active course of the level; FEW_LESSONS: see {@link #MIN_LESSONS}; UNKNOWN: cannot be read now. */
    public enum Status { READY, NO_COURSE, FEW_LESSONS, UNKNOWN }
    public record Part(String code, String title, String unit, int weight, long done, long total) {}
    public record Meter(Status status, int percent, List<Part> parts) {
        static Meter without(Status status) { return new Meter(status, 0, List.of()); }
    }

    private final CourseProgressService progress;
    private final ICourseRepository courses;
    private final IUserSubscriptionRepository subscriptions;
    private final IUserExerciseAttemptRepository attempts;
    private final AiConversationRepository conversations;
    private final XpEventRepository events;
    private final VocabularyDeckService decks;
    private final TrialRepository trials;

    public Meter measure(String userId, Realm realm) {
        if (!subscriptions.hasLevelAccess(userId, realm.levelId())) return Meter.without(Status.NO_COURSE);
        Map<Long, Long> lessons = progress.exerciseCounts(realm.levelId());
        if (lessons == null) return Meter.without(Status.UNKNOWN);
        if (lessons.size() < MIN_LESSONS) return Meter.without(Status.FEW_LESSONS);

        // Conversations and shadowing need the level's textbook deck; without it their share goes to the rest.
        boolean practice = decks.deckForLevel(realm.level()) != null;
        List<Long> exercised = lessons.entrySet().stream()
                .filter(lesson -> lesson.getValue() == null || lesson.getValue() > 0).map(Map.Entry::getKey).toList();
        int exerciseWeight = exercised.isEmpty() ? 0 : practice ? 20 : 30;
        List<Part> parts = new ArrayList<>();
        parts.add(new Part("LESSONS", "Bài học", "bài", 100 - exerciseWeight - (practice ? 30 : 0),
                progress.finished(userId, lessons).size(), lessons.size()));
        if (exerciseWeight > 0) parts.add(new Part("EXERCISES", "Bài tập từ " + GOOD_SCORE + " điểm", "bài", exerciseWeight,
                attempts.countLessonsScoring(userId, exercised, GOOD_SCORE), exercised.size()));
        if (practice) {
            List<Long> ids = courses.idsOfLevel(realm.levelId());
            parts.add(new Part("CONVERSATIONS", "Hội thoại AI", "cuộc", 15,
                    Math.min(CONVERSATIONS, conversations.countFinished(userId, ids, CONVERSATION_TURNS)), CONVERSATIONS));
            parts.add(new Part("SHADOWING", "Shadowing", "câu", 15,
                    Math.min(SHADOWING_LINES, shadowedLines(userId, ids)), SHADOWING_LINES));
        }
        Region region = Region.of(realm);
        if (region != null) parts.add(new Part(region.closing().name(), region.study(), "lần", CLOSING_BONUS,
                trials.existsByUserIdAndTypeAndPassedTrue(userId, region.closing()) ? 1 : 0, 1));
        double percent = 0;
        for (Part part : parts) percent += part.weight() * (double) part.done() / part.total();
        return new Meter(Status.READY, (int) Math.min(100, Math.floor(percent + 1e-9)), List.copyOf(parts));
    }

    /** Different sentences passed, from the reward keys "shadow:course:line:day". */
    private long shadowedLines(String userId, List<Long> courseIds) {
        Set<String> lines = new HashSet<>();
        for (String key : events.sourceKeys(userId, XpKind.SHADOWING)) {
            String[] parts = key.split(":");
            if (parts.length == 4 && courseIds.stream().anyMatch(id -> parts[1].equals(id.toString()))) lines.add(parts[2]);
        }
        return lines.size();
    }
}
