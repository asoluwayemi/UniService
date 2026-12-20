package com.uniservice.audit.repository;

import com.uniservice.audit.entity.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    @Query("select e from AuditEvent e where e.occurredAt >= :from and e.occurredAt < :to "
            + "and lower(e.actor) like lower(concat('%', :actor, '%')) order by e.occurredAt desc")
    Page<AuditEvent> search(@Param("from") Instant from, @Param("to") Instant to,
                            @Param("actor") String actor, Pageable pageable);
}
