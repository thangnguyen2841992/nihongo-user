package com.thang.nihongo_user.gamification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface DuelRepository extends JpaRepository<Duel, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Duel d where d.id = :id")
    Optional<Duel> lock(String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Duel d where d.code = :code")
    Optional<Duel> lockByCode(String code);

    @Query("select d from Duel d where (d.creator = :userId or d.opponent = :userId) and d.courseId = :courseId"
            + " and d.createdAt >= :since order by d.createdAt desc")
    List<Duel> recent(String userId, Long courseId, LocalDateTime since);

    long countByCreatorAndStatus(String creator, Duel.Status status);

    List<Duel> findByInvitedAndStatus(String invited, Duel.Status status);
}
