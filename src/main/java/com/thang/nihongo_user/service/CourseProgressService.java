package com.thang.nihongo_user.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserExerciseAttemptRepository;
import com.thang.nihongo_user.repository.LessonCompletionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Course progress: the share of the course's lessons the learner has finished. A lesson is finished when the learner
 * has marked it done AND has submitted its exercises with every question answered (in one attempt that covers all of
 * the lesson's current exercises). A lesson without exercises only needs to be marked done. Rounded down, so 100%
 * means every lesson is finished.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseProgressService {
    private final IStaffClient staff;
    private final LessonCompletionRepository completions;
    private final IUserExerciseAttemptRepository attempts;
    /** Lessons of a level change only when staff publish content: no need to ask for every page view. */
    private final Cache<Long, List<IStaffClient.LessonChecklistItem>> checklists = Caffeine.newBuilder()
            .maximumSize(100).expireAfterWrite(Duration.ofMinutes(5)).build();

    /** Percent (0-100) of the level's lessons the learner finished, or null when it cannot be known now. */
    public Integer progress(String userId, Long levelId) {
        Map<Long, Long> exercises = exerciseCounts(levelId);
        if (exercises == null || exercises.isEmpty()) return null;
        return (int) (finished(userId, exercises).size() * 100L / exercises.size());
    }

    /** Lesson id → number of exercises, for every lesson of the level's published books; null when unknown now. */
    public Map<Long, Long> exerciseCounts(Long levelId) {
        List<IStaffClient.LessonChecklistItem> lessons = lessons(levelId);
        if (lessons == null) return null;
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (var lesson : lessons) counts.put(lesson.lessonId(), lesson.exercises());
        return counts;
    }

    /** The lessons of the level's published books (cached a few minutes); null when unknown now. */
    public List<IStaffClient.LessonChecklistItem> lessons(Long levelId) {
        if (levelId == null) return null;
        List<IStaffClient.LessonChecklistItem> lessons = checklists.getIfPresent(levelId);
        if (lessons == null) {
            try {
                lessons = staff.lessonChecklist(levelId);
            } catch (RuntimeException unavailable) {
                // Expired course (no access any more) or staff-service down: the caller keeps the last known value.
                log.debug("Cannot read the lessons of level {}: {}", levelId, unavailable.toString());
                return null;
            }
            if (lessons == null) return null;
            checklists.put(levelId, lessons);
        }
        return lessons;
    }

    /**
     * The lessons among {@code exercises}' keys the learner finished: marked done, and every exercise answered in one
     * attempt. A null count means the number of exercises is unknown: one fully answered attempt is then enough.
     */
    public Set<Long> finished(String userId, Map<Long, Long> exercises) {
        if (exercises.isEmpty()) return Set.of();
        Set<Long> marked = new HashSet<>(completions.completedAmong(userId, exercises.keySet()));
        if (marked.isEmpty()) return Set.of();
        Map<Long, Integer> answered = new HashMap<>();
        for (var full : attempts.fullAttempts(userId, marked)) answered.merge(full.getLessonId(), full.getQuestions(), Math::max);
        Set<Long> done = new LinkedHashSet<>();
        for (var entry : exercises.entrySet()) {
            Long lesson = entry.getKey();
            if (!marked.contains(lesson)) continue;
            Long count = entry.getValue();
            boolean exercisesDone = count == null ? answered.containsKey(lesson)
                    : count == 0 || answered.getOrDefault(lesson, 0) >= count;
            if (exercisesDone) done.add(lesson);
        }
        return done;
    }

    /** Lessons marked done (for showing each step of a lesson separately). */
    public Set<Long> marked(String userId, Collection<Long> lessonIds) {
        return lessonIds.isEmpty() ? Set.of() : new HashSet<>(completions.completedAmong(userId, lessonIds));
    }

    /** Lesson → most questions answered in full in one attempt. */
    public Map<Long, Integer> fullyAnswered(String userId, Collection<Long> lessonIds) {
        Map<Long, Integer> answered = new HashMap<>();
        if (lessonIds.isEmpty()) return answered;
        for (var full : attempts.fullAttempts(userId, lessonIds)) answered.merge(full.getLessonId(), full.getQuestions(), Math::max);
        return answered;
    }
}
