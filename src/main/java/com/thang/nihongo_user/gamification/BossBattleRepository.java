package com.thang.nihongo_user.gamification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDate;
import java.util.Optional;

public interface BossBattleRepository extends JpaRepository<BossBattle, Long> {
    Optional<BossBattle> findByUserIdAndWeekStart(String userId, LocalDate weekStart);
    java.util.List<BossBattle> findByUserIdAndStatusOrderByWeekStartDesc(String userId, BossBattle.Status status);

    long countByUserIdAndStatus(String userId, BossBattle.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BossBattle b where b.userId = :userId and b.weekStart = :weekStart")
    Optional<BossBattle> lock(String userId, LocalDate weekStart);
}
