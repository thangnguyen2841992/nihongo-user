package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.dto.BookResponse;
import com.thang.nihongo_user.model.dto.ContentLocationResponse;
import com.thang.nihongo_user.model.dto.LessonResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

// Direct service-to-service call (via discovery): no extra gateway hop and no use of the learner's API rate limit.
@FeignClient(name = "staff-service",
        contextId = "staffClient", url = "${services.staff.url:}")
public interface IStaffClient {
    @org.springframework.web.bind.annotation.PostMapping("/api/staff/lessons/{id}/grade")
    com.thang.nihongo_user.model.dto.ExerciseGrade grade(@PathVariable("id") Long id, @org.springframework.web.bind.annotation.RequestBody java.util.Map<Long,String> answers);
    @GetMapping("/api/staff/getBooksByLevel")
    List<BookResponse> getBooksByLevel(@RequestParam("levelId") Long levelId);

    @GetMapping("/api/staff/lessons/{id}")
    LessonResponse getLessonById(@PathVariable Long id);

    @GetMapping("/api/staff/books/{bookId}/location")
    ContentLocationResponse getBookLocation(@PathVariable("bookId") Long bookId);

    /** Lessons of the level's published books with their exercise counts (for course progress). */
    record LessonChecklistItem(Long lessonId, String name, Long bookId, long exercises) {}
    @GetMapping("/api/staff/levels/{levelId}/lesson-checklist")
    List<LessonChecklistItem> lessonChecklist(@PathVariable("levelId") Long levelId);

    @GetMapping("/api/staff/lessons/{id}/location")
    ContentLocationResponse getLessonLocation(@PathVariable("id") Long id);
}
