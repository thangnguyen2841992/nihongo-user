package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.service.CourseProgressService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LessonExerciseProgressControllerTest {
    private final ICourseRepository courses = mock(ICourseRepository.class);
    private final CourseProgressService progress = mock(CourseProgressService.class);
    private final LessonExerciseProgressController controller = new LessonExerciseProgressController(courses, progress);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("u").build();

    @Test void tellsHowManyExercisesOfTheLessonWereAnsweredInOneAttempt() {
        var course = new Course();
        course.setCourseId(42L);
        course.setLevelId(4L);
        when(courses.findById(42L)).thenReturn(Optional.of(course));
        when(progress.exerciseCounts(4L)).thenReturn(Map.of(26L, 24L, 27L, 0L));
        when(progress.fullyAnswered("u", List.of(26L))).thenReturn(Map.of());
        when(progress.fullyAnswered("u", List.of(27L))).thenReturn(Map.of());

        var notYet = controller.exerciseProgress(jwt, 26L, 42L);
        assertEquals(24L, notYet.exercises());
        assertEquals(0, notYet.answered());
        assertFalse(notYet.done());
        assertTrue(controller.exerciseProgress(jwt, 27L, 42L).done(), "no exercises");

        when(progress.fullyAnswered("u", List.of(26L))).thenReturn(Map.of(26L, 24));
        assertTrue(controller.exerciseProgress(jwt, 26L, 42L).done());
    }
}
