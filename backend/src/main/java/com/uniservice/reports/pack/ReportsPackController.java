package com.uniservice.reports.pack;

import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.reports.pack.ReportsPackService.ReportFile;
import com.uniservice.reports.pack.ReportsPackService.ReportTimeoutException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * The audit-ready reports pack: one-click CSV and PDF downloads for HR and the system administrator, after an
 * HR step-up. Every download, including one that fails, is written to the audit log.
 */
@RestController
@RequestMapping("/api/reports-pack")
@RequiredArgsConstructor
public class ReportsPackController {

    private static final Logger log = LoggerFactory.getLogger(ReportsPackController.class);
    static final String ACCESS = "hasAuthority('REPORTS_PACK') and @hrStepUp.verified(authentication)";

    private final ReportsPackService service;
    private final AuditService audit;

    @GetMapping("/options")
    @PreAuthorize(ACCESS)
    public ReportsPackService.Options options() { return service.options(); }

    @GetMapping("/{report}")
    @PreAuthorize(ACCESS)
    public ResponseEntity<byte[]> download(@PathVariable String report,
                                           @RequestParam(defaultValue = "pdf") String format,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asAt,
                                           @RequestParam(required = false) String session,
                                           @AuthenticationPrincipal UserPrincipal principal,
                                           HttpServletRequest request) {
        String actor = principal == null ? "anonymous" : principal.getUsername();
        // What was asked for goes into the audit entry, whatever the query string looked like.
        String path = request.getRequestURI() + "?format=" + format + "&asAt=" + (asAt == null ? "today" : asAt)
                + (session == null || session.isBlank() ? "" : "&session=" + session.trim());
        int status = 500;
        try {
            ReportKind kind = ReportKind.fromSlug(report);
            ReportFormat fmt = ReportFormat.parse(format);
            ReportFile file = service.export(kind, fmt, asAt, session, describe(principal));
            status = 200;
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(file.contentType()))
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .body(file.bytes());
        } catch (IllegalArgumentException e) {
            status = 400;
            throw e;
        } catch (ReportTimeoutException e) {
            status = 503;
            log.warn("Reports pack download {} by {} ran out of time", path, actor);
            throw e;
        } finally {
            audit.record(actor, "GET", path, status, request.getRemoteAddr());
        }
    }

    @ExceptionHandler(ReportTimeoutException.class)
    public ResponseEntity<Map<String, String>> timedOut(ReportTimeoutException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", e.getMessage()));
    }

    private static String describe(UserPrincipal principal) {
        if (principal == null) return null;
        User u = principal.getUser();
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name + " (" + u.getUsername() + ")";
    }
}
