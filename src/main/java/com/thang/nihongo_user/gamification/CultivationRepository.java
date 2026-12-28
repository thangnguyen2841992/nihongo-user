package com.thang.nihongo_user.gamification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CultivationRepository extends JpaRepository<Cultivation, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cultivation c where c.userId = :userId")
    Optional<Cultivation> lock(String userId);
}
