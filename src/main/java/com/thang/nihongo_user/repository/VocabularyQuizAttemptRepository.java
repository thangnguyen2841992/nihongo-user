package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.VocabularyQuizAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;

public interface VocabularyQuizAttemptRepository extends JpaRepository<VocabularyQuizAttempt, Long> {
    interface UnitScore { int getUnit(); long getAttempts(); int getBestPercent(); LocalDateTime getLastSubmittedAt(); }

    @Query("select a.unit as unit, count(a) as attempts, max(a.percent) as bestPercent, max(a.submittedAt) as lastSubmittedAt"
            + " from VocabularyQuizAttempt a where a.userId = :userId and a.courseId = :courseId and a.deckId = :deckId"
            + " group by a.unit order by a.unit")
    List<UnitScore> scores(String userId, Long courseId, String deckId);

    @Query("select coalesce(max(a.percent), -1) from VocabularyQuizAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.deckId = :deckId and a.unit = :unit")
    int bestPercent(String userId, Long courseId, String deckId, int unit);

    /** Most questions answered in one attempt of a lesson scoring at least {@code minPercent} (0 when none). */
    @Query("select coalesce(max(a.total), 0) from VocabularyQuizAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.deckId = :deckId and a.unit = :unit"
            + " and a.percent >= :minPercent")
    int maxPassedTotal(String userId, Long courseId, String deckId, int unit, int minPercent);

    /** When the learner first took the lesson's quiz with at least {@code total} questions and {@code minPercent}. */
    @Query("select min(a.submittedAt) from VocabularyQuizAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.deckId = :deckId and a.unit = :unit"
            + " and a.total >= :total and a.percent >= :minPercent")
    LocalDateTime firstPassedAt(String userId, Long courseId, String deckId, int unit, int total, int minPercent);

    interface LearnerUnit { String getUserId(); Long getCourseId(); int getUnit(); }

    /** Every (learner, course, lesson unit) with at least one attempt scoring {@code minPercent} or more. */
    @Query("select distinct a.userId as userId, a.courseId as courseId, a.unit as unit from VocabularyQuizAttempt a"
            + " where a.percent >= :minPercent")
    List<LearnerUnit> passedUnits(int minPercent);
}
