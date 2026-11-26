package com.minibank.minibank.audit;

import com.minibank.minibank.transaction.TransferCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTransferCompleted(TransferCompletedEvent event) {
        // En un sistema real acá llamarías a SendGrid, Twilio, Firebase Cloud Messaging, etc.
        log.info("[NOTIFICACIÓN ENVIADA] Usuario {}: Se debitaron {} {} para la cuenta destino {}. TX: {}",
                event.userId(),
                event.amount(),
                event.currency(),
                event.toAccountId(),
                event.transactionId());
    }
}