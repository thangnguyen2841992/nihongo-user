package com.thang.nihongo_user.repository;

import com.thang.nihongo_user.model.WordGameSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Optional;

public interface WordGameSessionRepository extends JpaRepository<WordGameSession, String> {
    /** Locks the round so a double click cannot answer the same question twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from WordGameSession s where s.id = :id")
    Optional<WordGameSession> lockById(@Param("id") String id);

    /** Rounds older than this are of no use any more: finished ones are already stored as attempts. */
    @Modifying
    @Query("delete from WordGameSession s where s.createdAt < :before")
    int deleteCreatedBefore(@Param("before") LocalDateTime before);
}
