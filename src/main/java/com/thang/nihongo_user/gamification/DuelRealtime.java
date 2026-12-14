package com.thang.nihongo_user.gamification;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Tells both players that their duel changed, once the change is committed. */
@Component
@RequiredArgsConstructor
public class DuelRealtime {
    private final ObjectProvider<SimpMessagingTemplate> messaging;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void publish(DuelService.Notice notice) {
        var template = messaging.getIfAvailable();
        if (template != null) template.convertAndSendToUser(notice.userId(), "/queue/duel", notice);
    }
}
