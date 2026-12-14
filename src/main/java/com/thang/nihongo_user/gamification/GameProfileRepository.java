package com.thang.nihongo_user.gamification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface GameProfileRepository extends JpaRepository<GameProfile, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from GameProfile p where p.userId = :userId")
    Optional<GameProfile> lock(String userId);

    Optional<GameProfile> findByFriendCode(String friendCode);
    java.util.List<GameProfile> findByUserIdIn(java.util.Collection<String> userIds);
}
