package com.uniservice.audit.service;

import com.uniservice.audit.entity.AuditEvent;
import com.uniservice.audit.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int MAX_PAGE_SIZE = 200;

    private final AuditEventRepository repository;

    /** Never throws: auditing must not break the request being audited. */
    public void record(String actor, String method, String path, int status, String ip) {
        try {
            repository.save(AuditEvent.builder().occurredAt(Instant.now()).actor(actor).httpMethod(method)
                    .path(path.length() > 500 ? path.substring(0, 500) : path).status(status).ipAddress(ip).build());
        } catch (RuntimeException e) {
            log.warn("Could not record audit event for {} {}", method, path, e);
        }
    }

    public Page<AuditEvent> search(Instant from, Instant to, String actor, int page, int size) {
        return repository.search(from, to, actor == null ? "" : actor.trim(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE)));
    }
}
