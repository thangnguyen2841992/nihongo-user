package com.thang.nihongo_user.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** A learner's plan for one day (Vietnam time): which lessons to finish, by what time, and when to start reminding. */
@Entity @Getter @Setter
@Table(name = "study_plan", uniqueConstraints = @UniqueConstraint(name = "uk_study_plan_day", columnNames = {"user_uuid", "plan_date"}))
public class StudyPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_uuid", nullable = false, length = 36) private String userId;
    @Column(name = "plan_date", nullable = false) private LocalDate planDate;
    /** Finish-by time of that day, Vietnam time. */
    @Column(name = "deadline_time", nullable = false) private LocalTime deadline;
    /** Minutes before the deadline when the reminder ticker starts. */
    @Column(name = "remind_minutes", nullable = false) private int remindMinutes;
    @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "study_plan_lesson", joinColumns = @JoinColumn(name = "plan_id"))
    @OrderColumn(name = "position")
    private List<StudyPlanLesson> lessons = new ArrayList<>();
}
