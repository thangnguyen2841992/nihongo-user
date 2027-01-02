package com.thang.nihongo_user.gamification;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.time.LocalDateTime;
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

    long countByUserIdAndTypeAndPassedTrue(String userId, Trial.Type type);

    boolean existsByUserIdAndTypeAndPassedTrue(String userId, Trial.Type type);

    boolean existsByUserIdAndTypeAndPassedTrueAndDayGreaterThanEqual(String userId, Trial.Type type, LocalDate day);

    /** Numbers of the island beasts beaten in battle. */
    @Query("select distinct t.target from Trial t where t.userId = :userId and t.passed = true and t.type = com.thang.nihongo_user.gamification.Trial.Type.ISLAND")
    List<Integer> wonIslands(String userId);

    interface Breakthrough { String getId(); String getUserId(); Trial.Type getType(); Integer getTarget(); Integer getPlaced(); LocalDateTime getFinishedAt(); }

    /** Tests that moved a learner up, newest first. A failed entrance test of old may still have opened a lower realm. */
    @Query("""
            select t.id as id, t.userId as userId, t.type as type, t.target as target, t.placed as placed, t.finishedAt as finishedAt
            from Trial t where t.finishedAt >= :since and t.type not in (com.thang.nihongo_user.gamification.Trial.Type.VOID_PALACE, com.thang.nihongo_user.gamification.Trial.Type.ISLAND)
              and (t.type not in (com.thang.nihongo_user.gamification.Trial.Type.SECLUSION, com.thang.nihongo_user.gamification.Trial.Type.TELEPORT) or t.placed is not null) and (t.passed = true or exists (select 1 from Cultivation c
                where c.userId = t.userId and c.realm = t.placed and c.reachedAt >= t.createdAt
                  and c.reachedBy = com.thang.nihongo_user.gamification.Cultivation.Reason.ENTRANCE))
            order by t.finishedAt desc""")
    List<Breakthrough> breakthroughs(LocalDateTime since, Limit limit);
}
