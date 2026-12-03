package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.LessonCompletion;
import com.thang.nihongo_user.repository.GrammarQuizAttemptRepository;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.LessonCompletionRepository;
import com.thang.nihongo_user.repository.VocabularyQuizAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Starts every learner's "Học xong" over: copies table lesson_completion to a backup table, empties it, and ticks again
 * only the lessons whose quizzes the learner has passed ({@link LessonAutoCompletion}), dated when they were passed.
 * Hand ticks of lessons without a quiz are not kept (the backup table still has them).
 * <p>
 * Everything is worked out before anything is changed: if the lessons of a course cannot be read (staff-service down),
 * nothing is backed up or removed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LessonCompletionRecount {
    public record Result(String backupTable, long backedUp, long removed, int ticked, int learners) {}

    private static final DateTimeFormatter BACKUP_SUFFIX = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final LessonAutoCompletion auto;
    private final ICourseRepository courses;
    private final CourseProgressService progress;
    private final VocabularyQuizAttemptRepository vocabularyAttempts;
    private final GrammarQuizAttemptRepository grammarAttempts;
    private final LessonCompletionRepository completions;
    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactionManager;
    Clock clock = Clock.systemUTC();

    private record LearnerCourse(String userId, Long courseId) {}
    private record LearnerLesson(String userId, Long lessonId) {}

    /** One run at a time: two runs would back up and remove each other's work. */
    public synchronized Result run(String actor) {
        Map<LearnerLesson, LessonCompletion> ticks = recount();
        String table = "lesson_completion_backup_" + LocalDateTime.now(clock).format(BACKUP_SUFFIX);
        // DDL commits on its own in MariaDB: the backup is in place before the table is emptied.
        jdbc.execute("create table " + table + " as select * from lesson_completion");
        long backedUp = Objects.requireNonNullElse(jdbc.queryForObject("select count(*) from " + table, Long.class), 0L);
        long removed = Objects.requireNonNullElse(new TransactionTemplate(transactionManager).execute(status -> {
            long before = completions.count();
            completions.deleteAllInBatch();
            completions.saveAll(ticks.values());
            return before;
        }), 0L);
        int learners = (int) ticks.keySet().stream().map(LearnerLesson::userId).distinct().count();
        log.warn("Lesson completions recounted by {}: {} removed (backup {}: {} rows), {} ticked for {} learners",
                actor, removed, table, backedUp, ticks.size(), learners);
        return new Result(table, backedUp, removed, ticks.size(), learners);
    }

    /**
     * The lessons each learner passed. Only the lesson units with a passing quiz attempt are looked at: a lesson needs
     * every one of its quizzes passed, so any other lesson cannot be done.
     */
    Map<LearnerLesson, LessonCompletion> recount() {
        Map<LearnerCourse, Set<Integer>> taken = new LinkedHashMap<>();
        int pass = LessonAutoCompletion.PASS_PERCENT;
        vocabularyAttempts.passedUnits(pass).forEach(p -> taken.computeIfAbsent(
                new LearnerCourse(p.getUserId(), p.getCourseId()), k -> new HashSet<>()).add(p.getUnit()));
        grammarAttempts.passedUnits(pass).forEach(p -> taken.computeIfAbsent(
                new LearnerCourse(p.getUserId(), p.getCourseId()), k -> new HashSet<>()).add(p.getUnit()));

        Map<Long, Optional<Course>> courseById = new HashMap<>();
        Map<Long, List<IStaffClient.LessonChecklistItem>> lessonsByLevel = new HashMap<>();
        Map<LearnerLesson, LessonCompletion> ticks = new LinkedHashMap<>();
        for (var entry : taken.entrySet()) {
            var pair = entry.getKey();
            Course course = courseById.computeIfAbsent(pair.courseId(), id -> courses.findById(id)).orElse(null);
            if (course == null || course.getLevelId() == null) continue;
            var lessons = lessonsByLevel.computeIfAbsent(course.getLevelId(), level -> {
                var found = progress.lessons(level);
                if (found == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Không đọc được danh sách bài của cấp độ " + level + " (staff-service). Chưa xóa dữ liệu nào.");
                return found;
            });
            for (var lesson : lessons) {
                Integer unit = LessonAutoCompletion.unitOf(lesson.name());
                if (unit == null || !entry.getValue().contains(unit)) continue;
                var at = auto.passedAt(pair.userId(), course, unit);
                if (at.isEmpty()) continue;
                var key = new LearnerLesson(pair.userId(), lesson.lessonId());
                var existing = ticks.get(key);
                // The same lesson in two courses of the learner: keep the earlier pass.
                if (existing == null || at.get().isBefore(existing.getCompletedAt()))
                    ticks.put(key, completion(pair.userId(), lesson, at.get()));
            }
        }
        return ticks;
    }

    private static LessonCompletion completion(String userId, IStaffClient.LessonChecklistItem lesson, LocalDateTime at) {
        var completion = new LessonCompletion();
        completion.setUserId(userId);
        completion.setLessonId(lesson.lessonId());
        String name = lesson.name() == null ? "Bài " + lesson.lessonId() : lesson.name();
        completion.setName(name.substring(0, Math.min(255, name.length())));
        completion.setCompletedAt(at);
        return completion;
    }
}
