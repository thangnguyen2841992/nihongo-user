package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.AiConversationTurn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface AiConversationTurnRepository extends JpaRepository<AiConversationTurn, Long> {
    List<AiConversationTurn> findByConversationIdOrderBySeqAsc(String conversationId);
    long countByUserIdAndRoleAndCreatedAtGreaterThanEqual(String userId, String role, LocalDateTime since);
}
