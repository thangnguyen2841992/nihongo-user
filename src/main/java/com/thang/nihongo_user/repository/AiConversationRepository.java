package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.AiConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AiConversationRepository extends JpaRepository<AiConversation, String> {
    /** Finished conversations of the courses in which the learner spoke at least {@code turns} lines. */
    @Query("select count(c) from AiConversation c where c.userId = :userId and c.courseId in :courseIds"
            + " and c.status = 'FINISHED' and c.learnerTurns >= :turns")
    long countFinished(String userId, java.util.Collection<Long> courseIds, int turns);
    /** Which of the scenarios the learner has completed the mission of. */
    @Query("select distinct c.scenario from AiConversation c where c.userId = :userId and c.goalReached = true and c.scenario in :scenarios")
    List<String> reachedAmong(String userId, java.util.Collection<String> scenarios);
    Optional<AiConversation> findFirstByUserIdAndCourseIdAndScenarioAndStatusOrderByCreatedAtDesc(String userId, Long courseId, String scenario, String status);
    Optional<AiConversation> findByIdAndUserId(String id, String userId);
    long countByUserIdAndCreatedAtGreaterThanEqual(String userId, LocalDateTime since);
    List<AiConversation> findTop10ByUserIdAndCourseIdOrderByUpdatedAtDesc(String userId, Long courseId);

    /**
     * When the learner first sent a line with sequence number {@code seq} in a conversation focused on a lesson unit
     * (the opening line is 1, so the n-th learner line is 2n); null when no conversation got that far.
     */
    @Query("select min(t.createdAt) from AiConversationTurn t, AiConversation c where t.conversationId = c.id"
            + " and c.userId = :userId and c.courseId = :courseId and c.unit = :unit and t.role = 'LEARNER' and t.seq = :seq")
    LocalDateTime firstLineAt(String userId, Long courseId, int unit, int seq);
}
