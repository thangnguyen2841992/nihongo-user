package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.AiConversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AiConversationRepository extends JpaRepository<AiConversation, String> {
    Optional<AiConversation> findByIdAndUserId(String id, String userId);
    long countByUserIdAndCreatedAtGreaterThanEqual(String userId, LocalDateTime since);
    List<AiConversation> findTop10ByUserIdAndCourseIdOrderByUpdatedAtDesc(String userId, Long courseId);
}
