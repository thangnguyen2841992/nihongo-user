package com.thang.nihongo_user.gamification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OwnedCosmeticRepository extends JpaRepository<OwnedCosmetic, Long> {
    List<OwnedCosmetic> findByUserId(String userId);
    boolean existsByUserIdAndItem(String userId, Cosmetic item);
}
