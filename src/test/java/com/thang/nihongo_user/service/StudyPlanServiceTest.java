package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.StudyPlan;
import com.thang.nihongo_user.model.dto.ContentLocationResponse;
import com.thang.nihongo_user.repository.*;
import com.thang.nihongo_user.service.StudyPlanService.PlannedLesson;
import com.thang.nihongo_user.service.StudyPlanService.Save;
import com.thang.nihongo_user.service.StudyPlanService.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StudyPlanServiceTest {
    private final StudyPlanRepository plans = mock(StudyPlanRepository.class);
    private final IUserSubscriptionRepository subscriptions = mock(IUserSubscriptionRepository.class);
    private final ICourseRepository courses = mock(ICourseRepository.class);
    private final IStaffClient staff = mock(IStaffClient.class);
    private final LessonCompletionRepository completions = mock(LessonCompletionRepository.class);
    private final IUserExerciseAttemptRepository attempts = mock(IUserExerciseAttemptRepository.class);
    private final StudyPlanService service = new StudyPlanService(plans, subscriptions, courses, staff,
            new CourseProgressService(staff, completions, attempts));
    private final Map<String, StudyPlan> stored = new HashMap<>();
    private record Full(Long getLessonId, int getQuestions) implements IUserExerciseAttemptRepository.FullAttempt {}

    @BeforeEach void setUp() {
        // 2026-12-03 19:30 in Vietnam; the server runs in UTC.
        service.clock = Clock.fixed(Instant.parse("2026-12-03T12:30:00Z"), ZoneOffset.UTC);
        var course = new Course();
        course.setCourseId(42L);
        course.setLevelId(4L);
        when(courses.findById(42L)).thenReturn(Optional.of(course));
        when(subscriptions.existsActive("u", 42L)).thenReturn(true);
        when(staff.getLessonLocation(27L)).thenReturn(new ContentLocationResponse(9L, 4L, "Bài 27"));
        when(staff.getLessonLocation(28L)).thenReturn(new ContentLocationResponse(9L, 4L, "Bài 28"));
        when(staff.getLessonLocation(99L)).thenReturn(new ContentLocationResponse(5L, 3L, "Bài N3"));
        when(staff.lessonChecklist(4L)).thenReturn(List.of(new IStaffClient.LessonChecklistItem(27L, "Bài 27", 9L, 10), new IStaffClient.LessonChecklistItem(28L, "Bài 28", 9L, 0)));
        when(completions.completedAmong(eq("u"), anyCollection())).thenReturn(List.of());
        when(attempts.fullAttempts(eq("u"), anyCollection())).thenReturn(List.of());
        when(plans.findByUserIdAndPlanDate(eq("u"), any())).thenAnswer(i -> Optional.ofNullable(stored.get(i.getArgument(1).toString())));
        when(plans.save(any())).thenAnswer(i -> { StudyPlan p = i.getArgument(0); stored.put(p.getPlanDate().toString(), p); return p; });
    }

    @Test void savesTodaysLessonsWithAVietnamDeadlineAndReminderTime() {
        var plan = service.save("u", new Save(List.of(new PlannedLesson(42L, 27L), new PlannedLesson(42L, 28L), new PlannedLesson(42L, 27L)), "21:00", 30));
        assertEquals(LocalDate.of(2026, 12, 3), plan.date());
        assertEquals("21:00", plan.deadline());
        assertEquals(Instant.parse("2026-12-03T14:00:00Z").toEpochMilli(), plan.deadlineAt());
        assertEquals(Instant.parse("2026-12-03T13:30:00Z").toEpochMilli(), plan.remindAt());
        assertEquals(2, plan.total(), "a lesson picked twice counts once");
        assertEquals(Status.ACTIVE, plan.status());
        assertEquals(List.of("Bài 27", "Bài 28"), plan.lessons().stream().map(StudyPlanService.LessonStatus::name).toList());
    }

    @Test void aLessonIsFinishedOnlyWhenMarkedAndEveryExerciseAnswered() {
        service.save("u", new Save(List.of(new PlannedLesson(42L, 27L), new PlannedLesson(42L, 28L)), "21:00", 60));
        when(completions.completedAmong(eq("u"), anyCollection())).thenReturn(List.of(27L, 28L));
        when(attempts.fullAttempts(eq("u"), anyCollection())).thenReturn(List.of(new Full(27L, 8)));
        var plan = service.today("u").orElseThrow();
        assertEquals(1, plan.finished());
        var first = plan.lessons().get(0);
        assertTrue(first.marked());
        assertFalse(first.exercisesDone(), "8 of 10 exercises");
        assertTrue(plan.lessons().get(1).finished(), "no exercises: marking is enough");

        when(attempts.fullAttempts(eq("u"), anyCollection())).thenReturn(List.of(new Full(27L, 10)));
        assertEquals(Status.DONE, service.today("u").orElseThrow().status());
    }

    @Test void thePlanIsMissedAfterTheDeadline() {
        service.save("u", new Save(List.of(new PlannedLesson(42L, 27L)), "20:00", 15));
        service.clock = Clock.fixed(Instant.parse("2026-12-03T13:01:00Z"), ZoneOffset.UTC); // 20:01 in Vietnam
        assertEquals(Status.MISSED, service.today("u").orElseThrow().status());
    }

    @Test void rejectsInvalidPlans() {
        assertThrows(ResponseStatusException.class, () -> service.save("u", new Save(List.of(), "21:00", 60)));
        assertThrows(ResponseStatusException.class, () -> service.save("u", new Save(List.of(new PlannedLesson(42L, 27L)), "19:00", 60)), "deadline already passed");
        assertThrows(ResponseStatusException.class, () -> service.save("u", new Save(List.of(new PlannedLesson(42L, 27L)), "25:00", 60)));
        assertThrows(ResponseStatusException.class, () -> service.save("u", new Save(List.of(new PlannedLesson(42L, 27L)), "21:00", 45)));
        assertThrows(ResponseStatusException.class, () -> service.save("u", new Save(List.of(new PlannedLesson(42L, 99L)), "21:00", 60)), "lesson of another level");
        when(subscriptions.existsActive("u", 42L)).thenReturn(false);
        assertThrows(ResponseStatusException.class, () -> service.save("u", new Save(List.of(new PlannedLesson(42L, 27L)), "21:00", 60)));
        verify(plans, never()).save(any());
    }
}
