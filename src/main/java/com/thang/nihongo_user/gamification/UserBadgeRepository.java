package com.thang.nihongo_user.gamification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface UserBadgeRepository extends JpaRepository<UserBadge, Long> {
    List<UserBadge> findByUserIdOrderByEarnedAtAsc(String userId);
    boolean existsByUserIdAndBadge(String userId, Badge badge);
}
