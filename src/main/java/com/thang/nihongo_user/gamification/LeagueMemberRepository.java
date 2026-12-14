package com.thang.nihongo_user.gamification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LeagueMemberRepository extends JpaRepository<LeagueMember, Long> {
    Optional<LeagueMember> findByWeekStartAndUserId(LocalDate weekStart, String userId);
    List<LeagueMember> findByWeekStartAndTierAndGroupNo(LocalDate weekStart, int tier, int groupNo);
    long countByWeekStartAndTier(LocalDate weekStart, int tier);
    long countByUserIdAndPreviousOutcome(String userId, LeagueMember.Outcome outcome);

    /** The learner's most recent week before {@code weekStart}. */
    Optional<LeagueMember> findFirstByUserIdAndWeekStartBeforeOrderByWeekStartDesc(String userId, LocalDate weekStart);

    @Query("select max(m.groupNo) from LeagueMember m where m.weekStart = :weekStart and m.tier = :tier")
    Integer lastGroup(LocalDate weekStart, int tier);
}
