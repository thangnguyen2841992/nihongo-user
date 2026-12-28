package com.thang.nihongo_user.gamification;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Limit;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.*;
import java.util.List;
import java.util.concurrent.*;

/**
 * Tells every learner when one of them reaches a new realm or stage: at once over the socket, and for a day to those
 * who come online later. Shows the same short public name ("Lan T.") as the leagues.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Breakthroughs {
    public static final String TOPIC = "/topic/breakthrough";
    static final Duration RECENT = Duration.ofHours(24);
    static final int MAX = 5;
    static final String UNKNOWN = "Một học viên";

    /** A finished test moved the learner up. */
    public record Reached(String trialId, String userId, Trial.Type type, int realm, Instant at) {}
    /** {@code id} is the same live and later; {@code title}: "Trúc Cơ", or "Trúc Cơ trung kỳ" for a stage. */
    public record View(String id, String name, int realm, int stage, String title, Instant at) {}

    private final TrialRepository trials;
    private final LearnerNames names;
    private final ObjectProvider<SimpMessagingTemplate> messaging;
    Clock clock = Clock.systemUTC();
    /** Reading the name may ask another service: the learner's own answer does not wait for it. */
    private final ExecutorService background = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "breakthroughs");
        thread.setDaemon(true);
        return thread;
    });

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void publish(Reached reached) {
        background.execute(() -> {
            try {
                var template = messaging.getIfAvailable();
                if (template != null) template.convertAndSend(TOPIC, view(reached, names.of(reached.userId(), UNKNOWN)));
            } catch (RuntimeException e) {
                log.warn("Cannot announce a breakthrough: {}", e.toString());
            }
        });
    }

    /** Those of the last day, newest first. */
    public List<View> recent() {
        var rows = trials.breakthroughs(LocalDateTime.now(clock.withZone(TrialService.ZONE)).minus(RECENT), Limit.of(MAX));
        var known = names.of(rows.stream().map(TrialRepository.Breakthrough::getUserId).toList());
        return rows.stream().map(row -> view(new Reached(row.getId(), row.getUserId(), row.getType(),
                        row.getPlaced() == null ? row.getTarget() : row.getPlaced(), row.getFinishedAt().atZone(TrialService.ZONE).toInstant()),
                known.getOrDefault(row.getUserId(), UNKNOWN))).toList();
    }

    private static View view(Reached reached, String name) {
        Realm realm = Realm.values()[reached.realm()];
        int stage = reached.type() == Trial.Type.STAGE_LATE ? 3 : reached.type() == Trial.Type.STAGE_MIDDLE ? 2 : 1;
        return new View(reached.trialId(), name, realm.ordinal(), stage, stage == 1 ? realm.title() : realm.stageName(stage), reached.at());
    }

    @PreDestroy void stop() { background.shutdownNow(); }
}
