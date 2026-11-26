package com.minibank.minibank.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class AuditService {

    private final AuditEventRepository auditEventRepository;

    public AuditService(AuditEventRepository auditEventRepository) {
        this.auditEventRepository = auditEventRepository;
    }

    public Page<AuditEventResponse> getAuditEvents(Long userId, Instant from, Instant to, Pageable pageable) {
        Page<AuditEvent> events;

        if (userId != null && from != null && to != null) {
            events = auditEventRepository.findByUserIdAndCreatedAtBetween(userId, from, to, pageable);
        } else if (userId != null) {
            events = auditEventRepository.findByUserId(userId, pageable);
        } else if (from != null && to != null) {
            events = auditEventRepository.findByCreatedAtBetween(from, to, pageable);
        } else {
            events = auditEventRepository.findAll(pageable);
        }

        return events.map(AuditEventResponse::fromEntity);
    }
}