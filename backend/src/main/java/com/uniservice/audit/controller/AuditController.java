package com.uniservice.audit.controller;

import com.uniservice.audit.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('AUDIT_READ')")
public class AuditController {
    private final AuditService service;

    public record AuditEventResponse(Long id, Instant occurredAt, String actor, String method, String path, int status, String ip) {}
    public record AuditPage(List<AuditEventResponse> events, int page, int totalPages, long totalElements) {}

    @GetMapping("/events")
    public AuditPage events(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                            @RequestParam(required = false) String actor,
                            @RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "50") int size) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Instant start = (from != null ? from : today.minusDays(7)).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end = (to != null ? to : today).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        var result = service.search(start, end, actor, page, size);
        return new AuditPage(result.getContent().stream().map(e -> new AuditEventResponse(
                e.getId(), e.getOccurredAt(), e.getActor(), e.getHttpMethod(), e.getPath(), e.getStatus(), e.getIpAddress())).toList(),
                result.getNumber(), result.getTotalPages(), result.getTotalElements());
    }
}
