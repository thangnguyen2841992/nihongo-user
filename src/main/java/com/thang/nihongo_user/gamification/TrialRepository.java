package com.thang.nihongo_user.gamification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TrialRepository extends JpaRepository<Trial, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trial t where t.id = :id and t.userId = :userId")
    Optional<Trial> lock(String userId, String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trial t where t.userId = :userId and t.finishedAt is null order by t.createdAt")
    List<Trial> unfinished(String userId);

    interface StagePass { String getUserId(); Integer getTarget(); Trial.Type getType(); }

    /** Passed stage tests of several learners. */
    @Query("select t.userId as userId, t.target as target, t.type as type from Trial t where t.userId in :userIds and t.passed = true and t.type in (com.thang.nihongo_user.gamification.Trial.Type.STAGE_MIDDLE, com.thang.nihongo_user.gamification.Trial.Type.STAGE_LATE)")
    List<StagePass> passedStages(java.util.Collection<String> userIds);

    boolean existsByUserIdAndTypeAndDay(String userId, Trial.Type type, LocalDate day);

    @Query("select max(t.day) from Trial t where t.userId = :userId and t.type = :type and t.target = :target")
    LocalDate lastDay(String userId, Trial.Type type, int target);
}
