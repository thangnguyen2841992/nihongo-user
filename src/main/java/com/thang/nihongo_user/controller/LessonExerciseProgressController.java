package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.repository.ICourseRepository;
import com.thang.nihongo_user.service.CourseProgressService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * The exercise part of a lesson for course progress: how many exercises the lesson has and the most of them the
 * learner answered in one attempt. A lesson counts in the course progress once it is ticked "học xong" and done here.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/nihongo-user/study/lessons")
@PreAuthorize("hasAnyRole('USER','STAFF','ADMIN')")
public class LessonExerciseProgressController {
    /** exercises: null when the lesson list cannot be read now; done: every exercise answered in one attempt. */
    public record ExerciseProgress(Long exercises, int answered, boolean done) {}

    private final ICourseRepository courses;
    private final CourseProgressService progress;

    @GetMapping("/{lessonId}/exercise-progress")
    public ExerciseProgress exerciseProgress(@AuthenticationPrincipal Jwt jwt, @PathVariable Long lessonId,
                                             @RequestParam Long courseId) {
        var course = courses.findById(courseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học"));
        var counts = progress.exerciseCounts(course.getLevelId());
        Long exercises = counts == null ? null : counts.get(lessonId);
        int answered = progress.fullyAnswered(jwt.getSubject(), List.of(lessonId)).getOrDefault(lessonId, 0);
        // Same rule as CourseProgressService.finished: unknown count → one fully answered attempt is enough.
        boolean done = exercises == null ? answered > 0 : exercises == 0 || answered >= exercises;
        return new ExerciseProgress(exercises, answered, done);
    }
}
