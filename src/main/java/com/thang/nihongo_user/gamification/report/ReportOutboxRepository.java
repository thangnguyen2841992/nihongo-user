package com.thang.nihongo_user.gamification.report;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;

public interface ReportOutboxRepository extends JpaRepository<ReportOutbox, String> {
    @org.springframework.transaction.annotation.Transactional
    @Modifying
    @Query("delete from ReportOutbox r where r.publishedAt is not null and r.publishedAt < :cutoff")
    int removePublishedBefore(@Param("cutoff") Instant cutoff);

    @Query("select min(r.nextAttemptAt) from ReportOutbox r where r.publishedAt is null")
    Instant nextAttemptAt();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReportOutbox r where r.publishedAt is null and r.nextAttemptAt <= :now order by r.createdAt, r.id")
    List<ReportOutbox> lockDue(@Param("now") Instant now, Pageable page);

    @Modifying
    @Query("update ReportOutbox r set r.publishedAt = :publishedAt, r.claimedUntil = null where r.id = :id and r.attempts = :attempt and r.publishedAt is null")
    int markPublished(@Param("id") String id, @Param("attempt") int attempt, @Param("publishedAt") Instant publishedAt);

    @Modifying
    @Query("update ReportOutbox r set r.nextAttemptAt = :nextAttemptAt, r.claimedUntil = null where r.id = :id and r.attempts = :attempt and r.publishedAt is null")
    int retryAt(@Param("id") String id, @Param("attempt") int attempt, @Param("nextAttemptAt") Instant nextAttemptAt);
}
