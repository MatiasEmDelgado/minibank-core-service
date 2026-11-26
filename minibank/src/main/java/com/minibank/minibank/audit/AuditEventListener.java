package com.minibank.minibank.audit;

import com.minibank.minibank.transaction.TransferCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AuditEventListener {

    private static final Logger log = LoggerFactory.getLogger(AuditEventListener.class);

    private final AuditEventRepository auditEventRepository;

    public AuditEventListener(AuditEventRepository auditEventRepository) {
        this.auditEventRepository = auditEventRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTransferCompleted(TransferCompletedEvent event) {
        log.info("Procesando evento de auditoría para transacción {}", event.transactionId());

        try {
            AuditEvent auditEvent = new AuditEvent(
                    AuditEventType.TRANSFER_COMPLETED,
                    event.userId(),
                    event.fromAccountId(),
                    event.toAccountId(),
                    event.amount(),
                    event.currency(),
                    event.transactionId(),
                    event.metadata()
            );

            auditEventRepository.save(auditEvent);
            log.info("Evento de auditoría persistido en MongoDB con éxito para TX {}", event.transactionId());

        } catch (Exception e) {
            // PROBLEMA DE DOBLE ESCRITURA:
            // Postgres ya hizo COMMIT. Si Mongo falla, NO podemos tirar abajo la transferencia.
            // Logueamos con severidad ERROR para alertas/monitoreo (Datadog, Kibana, etc.)
            log.error("Fallo crítico: No se pudo registrar la auditoría en MongoDB para TX {}. Error: {}",
                    event.transactionId(), e.getMessage(), e);
        }
    }
}