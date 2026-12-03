package com.thang.nihongo_user.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One lesson of a day's study plan, with where it lives (for the "study now" link and its exercise count). */
@Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class StudyPlanLesson {
    @Column(name = "lesson_id", nullable = false) private Long lessonId;
    @Column(name = "course_id", nullable = false) private Long courseId;
    @Column(name = "book_id") private Long bookId;
    @Column(name = "level_id") private Long levelId;
    @Column(name = "lesson_name", nullable = false, length = 255) private String name;
}
