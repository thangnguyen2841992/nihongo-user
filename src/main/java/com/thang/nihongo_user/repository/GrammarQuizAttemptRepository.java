package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.GrammarQuizAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;

public interface GrammarQuizAttemptRepository extends JpaRepository<GrammarQuizAttempt, Long> {
    boolean existsByUserIdAndCourseIdInAndSubmittedAtBefore(String userId, java.util.Collection<Long> courseIds, LocalDateTime time);

    interface UnitScore { int getUnit(); long getAttempts(); int getBestPercent(); LocalDateTime getLastSubmittedAt(); }

    @Query("select a.unit as unit, count(a) as attempts, max(a.percent) as bestPercent, max(a.submittedAt) as lastSubmittedAt"
            + " from GrammarQuizAttempt a where a.userId = :userId and a.courseId = :courseId and a.bankId = :bankId"
            + " group by a.unit order by a.unit")
    List<UnitScore> scores(String userId, Long courseId, String bankId);

    @Query("select coalesce(max(a.percent), -1) from GrammarQuizAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.bankId = :bankId and a.unit = :unit")
    int bestPercent(String userId, Long courseId, String bankId, int unit);

    /** Most questions answered in one attempt of a lesson scoring at least {@code minPercent} (0 when none). */
    @Query("select coalesce(max(a.total), 0) from GrammarQuizAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.bankId = :bankId and a.unit = :unit"
            + " and a.percent >= :minPercent")
    int maxPassedTotal(String userId, Long courseId, String bankId, int unit, int minPercent);

    /** When the learner first took the lesson's quiz with at least {@code total} questions and {@code minPercent}. */
    @Query("select min(a.submittedAt) from GrammarQuizAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.bankId = :bankId and a.unit = :unit"
            + " and a.total >= :total and a.percent >= :minPercent")
    LocalDateTime firstPassedAt(String userId, Long courseId, String bankId, int unit, int total, int minPercent);

    interface LearnerUnit { String getUserId(); Long getCourseId(); int getUnit(); }

    /** Every (learner, course, lesson unit) with at least one attempt scoring {@code minPercent} or more. */
    @Query("select distinct a.userId as userId, a.courseId as courseId, a.unit as unit from GrammarQuizAttempt a"
            + " where a.percent >= :minPercent")
    List<LearnerUnit> passedUnits(int minPercent);
}
