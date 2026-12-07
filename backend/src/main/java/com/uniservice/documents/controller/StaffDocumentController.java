package com.uniservice.documents.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.documents.dto.StaffDocumentResponse;
import com.uniservice.documents.entity.DocumentType;
import com.uniservice.documents.service.StaffDocumentService;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/staff-documents")
@RequiredArgsConstructor
public class StaffDocumentController {
    private static final String MANAGE = "hasAuthority('DOCUMENT_MANAGE') and @hrStepUp.verified(authentication)";

    private final StaffDocumentService service;
    private final FileStorageService storage;

    @PostMapping(value = "/staff/{staffProfileId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public StaffDocumentResponse upload(@PathVariable Long staffProfileId,
                                        @RequestParam("file") MultipartFile file,
                                        @RequestParam DocumentType docType,
                                        @RequestParam String title,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.upload(staffProfileId, file, docType, title, expiryDate, p.getUser());
    }

    @GetMapping("/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public List<StaffDocumentResponse> forStaff(@PathVariable Long staffProfileId) { return service.forStaff(staffProfileId); }

    @GetMapping("/expiring") @PreAuthorize(MANAGE)
    public List<StaffDocumentResponse> expiring(@RequestParam(defaultValue = "60") int days) { return service.expiring(days); }

    @DeleteMapping("/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/mine")
    public List<StaffDocumentResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        boolean manager = p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("DOCUMENT_MANAGE"));
        StoredDocument doc = service.fileFor(id, p.getUser(), manager);
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
