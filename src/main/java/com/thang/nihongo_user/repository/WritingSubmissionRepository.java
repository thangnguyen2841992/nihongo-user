package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.WritingSubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface WritingSubmissionRepository extends JpaRepository<WritingSubmission, String> {
    Optional<WritingSubmission> findByIdAndUserId(String id, String userId);
    long countByUserIdAndCreatedAtGreaterThanEqual(String userId, LocalDateTime since);
    List<WritingSubmission> findTop20ByUserIdAndCourseIdOrderByCreatedAtDesc(String userId, Long courseId);

    /** When the learner first scored at least {@code minScore} in a composition focused on a lesson unit, or null. */
    @Query("select min(s.createdAt) from WritingSubmission s where s.userId = :userId and s.courseId = :courseId"
            + " and s.unit = :unit and s.score >= :minScore")
    LocalDateTime firstPassedAt(String userId, Long courseId, int unit, int minScore);
}
