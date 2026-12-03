package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.StudyPlan;
import com.thang.nihongo_user.model.StudyPlanLesson;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserSubscriptionRepository;
import com.thang.nihongo_user.repository.StudyPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * "Today's goal" lessons: the learner picks the lessons to finish today and a finish-by time; the app shows a looping
 * reminder ticker from {@code remindMinutes} before that time until the lessons are finished or the time has passed.
 * A lesson is finished by the same rule as course progress (marked done and every exercise answered).
 */
@Service
@RequiredArgsConstructor
public class StudyPlanService {
    /** Days start at midnight Vietnam time, whatever zone the server runs in. */
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Set<Integer> REMIND_CHOICES = Set.of(15, 30, 60, 120);
    static final int MAX_LESSONS = 10;

    public enum Status { ACTIVE, DONE, MISSED }
    public record PlannedLesson(Long courseId, Long lessonId) {}
    public record Save(List<PlannedLesson> lessons, String deadline, Integer remindMinutes) {}
    public record LessonStatus(Long lessonId, Long courseId, Long bookId, String name, boolean marked,
                               Long exercises, boolean exercisesDone, boolean finished) {}
    public record Plan(LocalDate date, String deadline, long deadlineAt, long remindAt, int remindMinutes,
                       Status status, int finished, int total, List<LessonStatus> lessons) {}

    private final StudyPlanRepository plans;
    private final IUserSubscriptionRepository subscriptions;
    private final ICourseRepository courses;
    private final IStaffClient staff;
    private final CourseProgressService progress;
    Clock clock = Clock.systemDefaultZone();

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    /** Today's plan with the state of each lesson, or empty when the learner set none today. */
    public Optional<Plan> today(String userId) {
        return plans.findByUserIdAndPlanDate(userId, today()).map(plan -> view(userId, plan));
    }

    public Plan save(String userId, Save request) {
        if (request == null || request.lessons() == null || request.lessons().isEmpty())
            throw bad("Chọn ít nhất một bài cần học hôm nay.");
        if (request.lessons().size() > MAX_LESSONS) throw bad("Mỗi ngày chọn tối đa " + MAX_LESSONS + " bài.");
        int remind = request.remindMinutes() == null ? 60 : request.remindMinutes();
        if (!REMIND_CHOICES.contains(remind)) throw bad("Thời điểm nhắc không hợp lệ.");
        LocalTime deadline;
        try {
            deadline = LocalTime.parse(request.deadline() == null ? "" : request.deadline().strip());
        } catch (DateTimeParseException e) {
            throw bad("Giờ hoàn thành không hợp lệ.");
        }
        LocalDate day = today();
        if (!day.atTime(deadline).atZone(ZONE).toInstant().isAfter(clock.instant()))
            throw bad("Giờ hoàn thành phải muộn hơn bây giờ.");

        // Remote checks (access to each lesson) run before any database write.
        List<StudyPlanLesson> lessons = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (var planned : request.lessons()) {
            if (planned == null || planned.courseId() == null || planned.lessonId() == null) throw bad("Bài học không hợp lệ.");
            if (!seen.add(planned.lessonId())) continue;
            if (!subscriptions.existsActive(userId, planned.courseId()))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn cần khóa học còn hạn để đặt mục tiêu cho bài này.");
            var course = courses.findById(planned.courseId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
            com.thang.nihongo_user.model.dto.ContentLocationResponse location;
            try {
                location = staff.getLessonLocation(planned.lessonId());
            } catch (RuntimeException e) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học hoặc bạn chưa có quyền học bài này.");
            }
            if (location == null || (course.getLevelId() != null && !course.getLevelId().equals(location.levelId())))
                throw bad("Bài học không thuộc khóa học đã chọn.");
            lessons.add(new StudyPlanLesson(planned.lessonId(), planned.courseId(), location.bookId(), location.levelId(),
                    location.name() == null || location.name().isBlank() ? "Bài " + planned.lessonId() : truncate(location.name())));
        }

        StudyPlan plan = plans.findByUserIdAndPlanDate(userId, day).orElseGet(StudyPlan::new);
        plan.setUserId(userId);
        plan.setPlanDate(day);
        plan.setDeadline(deadline.withSecond(0).withNano(0));
        plan.setRemindMinutes(remind);
        plan.setUpdatedAt(LocalDateTime.now(clock));
        plan.getLessons().clear();
        plan.getLessons().addAll(lessons);
        return view(userId, plans.save(plan));
    }

    public void delete(String userId) {
        plans.findByUserIdAndPlanDate(userId, today()).ifPresent(plans::delete);
    }

    private Plan view(String userId, StudyPlan plan) {
        // Exercise counts per lesson, from the (cached) lesson list of each level in the plan.
        Map<Long, Long> exercises = new LinkedHashMap<>();
        Map<Long, Map<Long, Long>> byLevel = new HashMap<>();
        for (var lesson : plan.getLessons()) {
            Map<Long, Long> counts = lesson.getLevelId() == null ? null
                    : byLevel.computeIfAbsent(lesson.getLevelId(), progress::exerciseCounts);
            exercises.put(lesson.getLessonId(), counts == null ? null : counts.get(lesson.getLessonId()));
        }
        Set<Long> finished = progress.finished(userId, exercises);
        Set<Long> marked = progress.marked(userId, exercises.keySet());
        Map<Long, Integer> answered = progress.fullyAnswered(userId, exercises.keySet());

        List<LessonStatus> lessons = plan.getLessons().stream().map(lesson -> {
            Long count = exercises.get(lesson.getLessonId());
            boolean exercisesDone = count == null ? answered.containsKey(lesson.getLessonId())
                    : count == 0 || answered.getOrDefault(lesson.getLessonId(), 0) >= count;
            return new LessonStatus(lesson.getLessonId(), lesson.getCourseId(), lesson.getBookId(), lesson.getName(),
                    marked.contains(lesson.getLessonId()), count, exercisesDone, finished.contains(lesson.getLessonId()));
        }).toList();

        Instant deadlineAt = plan.getPlanDate().atTime(plan.getDeadline()).atZone(ZONE).toInstant();
        Instant remindAt = deadlineAt.minus(Duration.ofMinutes(plan.getRemindMinutes()));
        int done = (int) lessons.stream().filter(LessonStatus::finished).count();
        Status status = done == lessons.size() ? Status.DONE : clock.instant().isAfter(deadlineAt) ? Status.MISSED : Status.ACTIVE;
        return new Plan(plan.getPlanDate(), String.format("%02d:%02d", plan.getDeadline().getHour(), plan.getDeadline().getMinute()),
                deadlineAt.toEpochMilli(), remindAt.toEpochMilli(), plan.getRemindMinutes(), status, done, lessons.size(), lessons);
    }

    private static String truncate(String value) {
        String text = value.strip();
        return text.length() <= 255 ? text : text.substring(0, 255);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
