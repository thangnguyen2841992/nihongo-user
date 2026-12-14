package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.WordGameAttempt;
import com.thang.nihongo_user.service.WordGameService;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;

public interface WordGameAttemptRepository extends JpaRepository<WordGameAttempt, Long> {
    interface ModeScore { WordGameService.Mode getMode(); long getAttempts(); int getBestScore(); LocalDateTime getLastPlayedAt(); }
    interface Ranked { String getUserId(); int getBestScore(); long getRounds(); }

    @Query("select a.mode as mode, count(a) as attempts, max(a.score) as bestScore, max(a.submittedAt) as lastPlayedAt"
            + " from WordGameAttempt a where a.userId = :userId and a.courseId = :courseId group by a.mode")
    List<ModeScore> scores(String userId, Long courseId);

    @Query("select coalesce(max(a.score), -1) from WordGameAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.mode = :mode")
    int bestScore(String userId, Long courseId, WordGameService.Mode mode);

    /** Best score of each player of a course and mode since a time, highest first. */
    @Query("select a.userId as userId, max(a.score) as bestScore, count(a) as rounds from WordGameAttempt a"
            + " where a.courseId = :courseId and a.mode = :mode and a.submittedAt >= :since"
            + " group by a.userId order by max(a.score) desc, a.userId")
    List<Ranked> ranking(Long courseId, WordGameService.Mode mode, LocalDateTime since, Pageable page);

    @Query("select coalesce(max(a.score), -1) from WordGameAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.mode = :mode and a.submittedAt >= :since")
    int bestScoreSince(String userId, Long courseId, WordGameService.Mode mode, LocalDateTime since);

    @Query("select count(a) from WordGameAttempt a"
            + " where a.userId = :userId and a.courseId = :courseId and a.mode = :mode and a.submittedAt >= :since")
    long roundsSince(String userId, Long courseId, WordGameService.Mode mode, LocalDateTime since);

    /** Players whose best score since a time is higher than {@code score}: their number gives a player's rank. */
    @Query("select a.userId from WordGameAttempt a"
            + " where a.courseId = :courseId and a.mode = :mode and a.submittedAt >= :since"
            + " group by a.userId having max(a.score) > :score")
    List<String> playersAbove(Long courseId, WordGameService.Mode mode, LocalDateTime since, int score);

    /** Longest combo and best score of all the learner's rounds, for badges. */
    interface Records { Integer getMaxCombo(); Integer getBestScore(); }

    @Query("select max(a.maxCombo) as maxCombo, max(a.score) as bestScore from WordGameAttempt a where a.userId = :userId")
    Records records(String userId);
}
