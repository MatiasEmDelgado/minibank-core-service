package com.minibank.minibank.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;

public interface AuditEventRepository extends MongoRepository<AuditEvent, String> {

    Page<AuditEvent> findByUserId(Long userId, Pageable pageable);

    Page<AuditEvent> findByCreatedAtBetween(Instant from, Instant to, Pageable pageable);

    Page<AuditEvent> findByUserIdAndCreatedAtBetween(Long userId, Instant from, Instant to, Pageable pageable);
}