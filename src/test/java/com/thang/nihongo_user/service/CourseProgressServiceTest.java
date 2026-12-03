package com.thang.nihongo_user.service;

import com.thang.nihongo_user.repository.IStaffClient;
import com.thang.nihongo_user.repository.IUserExerciseAttemptRepository;
import com.thang.nihongo_user.repository.LessonCompletionRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CourseProgressServiceTest {
    private final IStaffClient staff = mock(IStaffClient.class);
    private final LessonCompletionRepository completions = mock(LessonCompletionRepository.class);
    private final IUserExerciseAttemptRepository attempts = mock(IUserExerciseAttemptRepository.class);
    private final CourseProgressService service = new CourseProgressService(staff, completions, attempts);

    private static IStaffClient.LessonChecklistItem lesson(long id, long exercises) {
        return new IStaffClient.LessonChecklistItem(id, "Bài " + id, 1L, exercises);
    }
    private record Full(Long getLessonId, int getQuestions) implements IUserExerciseAttemptRepository.FullAttempt {}

    @Test void aLessonCountsOnlyWhenMarkedDoneAndEveryExerciseWasAnswered() {
        when(staff.lessonChecklist(3L)).thenReturn(List.of(
                lesson(1, 10),  // marked done, all 10 answered            → done
                lesson(2, 10),  // marked done, attempt left questions out  → not done
                lesson(3, 10),  // all answered but not marked done         → not done
                lesson(4, 0),   // marked done, no exercises                → done
                lesson(5, 12),  // marked done, answered all of an older 10 → not done (exercises were added)
                lesson(6, 5),   // nothing                                  → not done
                lesson(7, 5),   // marked done, answered all                → done
                lesson(8, 5)));  // marked done, answered all                → done
        when(completions.completedAmong(eq("u"), anyCollection())).thenReturn(List.of(1L, 2L, 4L, 5L, 7L, 8L));
        when(attempts.fullAttempts(eq("u"), anyCollection())).thenReturn(List.of(
                new Full(1L, 10), new Full(3L, 10), new Full(5L, 10), new Full(7L, 5), new Full(8L, 5)));

        assertEquals(50, service.progress("u", 3L)); // 4 of 8 lessons
    }

    @Test void roundsDownSoOnlyAFinishedCourseShowsOneHundred() {
        when(staff.lessonChecklist(4L)).thenReturn(List.of(lesson(1, 0), lesson(2, 0), lesson(3, 0)));
        when(completions.completedAmong(eq("u"), anyCollection())).thenReturn(List.of(1L, 2L));
        assertEquals(66, service.progress("u", 4L));
        when(completions.completedAmong(eq("u"), anyCollection())).thenReturn(List.of(1L, 2L, 3L));
        assertEquals(100, service.progress("u", 4L));
    }

    @Test void unknownWhenTheLessonListCannotBeReadOrIsEmpty() {
        when(staff.lessonChecklist(5L)).thenThrow(new RuntimeException("staff down"));
        assertNull(service.progress("u", 5L));
        when(staff.lessonChecklist(6L)).thenReturn(List.of());
        assertNull(service.progress("u", 6L));
        assertNull(service.progress("u", null));
    }
}
