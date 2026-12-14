package com.thang.nihongo_user.gamification.report;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** Claim → send → mark, exactly like {@code ExpenseOutboxPublisher}, for topic {@code study.events.v1}. */
@Service
public class ReportOutboxPublisher {
    private static final org.slf4j.Logger events = org.slf4j.LoggerFactory.getLogger("nihongo.kafka.study");
    private static final long CLAIM_LEASE_SECONDS = 45;
    private final ReportOutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final PlatformTransactionManager transactionManager;
    @Value("${study.events.topic:study.events.v1}") private String topic = "study.events.v1";

    public ReportOutboxPublisher(ReportOutboxRepository outbox,
                                 @Qualifier("walletKafkaTemplate") KafkaTemplate<String, String> kafka,
                                 PlatformTransactionManager transactionManager) {
        this.outbox = outbox; this.kafka = kafka; this.transactionManager = transactionManager;
    }

    private record Claim(String id, String userId, String payload, int attempt) {}

    public boolean publishNext() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Claim claim = transaction.execute(status -> {
            var rows = outbox.lockDue(Instant.now(), PageRequest.of(0, 1));
            if (rows.isEmpty()) return null;
            var row = rows.get(0);
            int attempt = Math.addExact(row.getAttempts(), 1);
            row.setAttempts(attempt);
            row.setNextAttemptAt(Instant.now().plusSeconds(CLAIM_LEASE_SECONDS));
            row.setClaimedUntil(row.getNextAttemptAt());
            outbox.saveAndFlush(row);
            return new Claim(row.getId(), row.getUserId(), row.getPayload(), attempt);
        });
        if (claim == null) return false;
        try {
            kafka.send(topic, claim.userId(), claim.payload()).get(10, TimeUnit.SECONDS);
            events.info("event=published topic={} eventId={} attempt={}", topic, claim.id(), claim.attempt());
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            long backoffSeconds = Math.min(600, 1L << Math.min(claim.attempt(), 9));
            transaction.executeWithoutResult(status ->
                    outbox.retryAt(claim.id(), claim.attempt(), Instant.now().plusSeconds(backoffSeconds)));
            events.warn("event=retry topic={} eventId={} attempt={} failure={}", topic, claim.id(), claim.attempt(), e.getClass().getSimpleName());
            return true;
        }
        transaction.executeWithoutResult(status -> outbox.markPublished(claim.id(), claim.attempt(), Instant.now()));
        return true;
    }
}
