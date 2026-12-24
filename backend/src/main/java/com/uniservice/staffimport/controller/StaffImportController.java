package com.uniservice.staffimport.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.staffimport.dto.StaffImportDtos.*;
import com.uniservice.staffimport.service.StaffImportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Bulk staff import for HR: template, upload and preview, import, history and problem reports. */
@RestController
@RequestMapping("/api/staff-imports")
@RequiredArgsConstructor
@PreAuthorize(StaffImportController.IMPORT)
public class StaffImportController {

    static final String IMPORT = "hasAuthority('STAFF_IMPORT') and @hrStepUp.verified(authentication)";

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final StaffImportService service;

    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        return csv("staff-import-template.csv", service.template());
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Preview preview(@RequestParam("file") MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.preview(file, p.getUser());
    }

    @PostMapping("/{id}/apply")
    public Summary apply(@PathVariable Long id, @Valid @RequestBody ApplyRequest body,
                         @AuthenticationPrincipal UserPrincipal p) {
        StaffImportService.Applied applied = service.apply(id, body.mode(), p.getUser());
        service.sendSetPasswordLinks(applied.newAccountEmails());
        return applied.summary();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> discard(@PathVariable Long id) {
        service.discard(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public List<Summary> history() {
        return service.history();
    }

    @GetMapping("/{id}/error-report")
    public ResponseEntity<byte[]> errorReport(@PathVariable Long id) {
        StaffImportService.ErrorReport report = service.errorReport(id);
        return csv(report.fileName(), report.content());
    }

    private static ResponseEntity<byte[]> csv(String fileName, byte[] body) {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName,
                        java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }
}
