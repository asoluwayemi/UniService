package com.uniservice.letters.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.letters.dto.LetterDtos.*;
import com.uniservice.letters.entity.LetterRequestStatus;
import com.uniservice.letters.service.LetterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/letters")
@RequiredArgsConstructor
public class LetterController {

    private static final String MANAGE = "hasAuthority('LETTER_MANAGE') and @hrStepUp.verified(authentication)";

    private final LetterService service;

    // ---- anyone: check a letter ----

    @GetMapping("/verify/{code}")
    public Verification verify(@PathVariable String code) { return service.verify(code); }

    // ---- staff ----

    @GetMapping("/mine")
    public MyLetters mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/requests")
    public RequestResponse request(@Valid @RequestBody StaffRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.request(body, p.getUser());
    }

    @PostMapping("/mine/requests/{id}/cancel")
    public RequestResponse cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, p.getUser());
    }

    @GetMapping("/mine/{id}/pdf")
    public ResponseEntity<byte[]> myPdf(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return pdf(service.myPdf(id, p.getUser()));
    }

    // ---- HR ----

    @GetMapping("/templates") @PreAuthorize(MANAGE)
    public List<TemplateResponse> templates() { return service.templates(); }

    @GetMapping("/placeholders") @PreAuthorize(MANAGE)
    public List<Placeholder> placeholders() { return service.placeholders(); }

    @PostMapping("/templates") @PreAuthorize(MANAGE)
    public TemplateResponse createTemplate(@Valid @RequestBody TemplateRequest body) { return service.createTemplate(body); }

    @PutMapping("/templates/{id}") @PreAuthorize(MANAGE)
    public TemplateResponse updateTemplate(@PathVariable Long id, @Valid @RequestBody TemplateRequest body) {
        return service.updateTemplate(id, body);
    }

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @PostMapping("/preview") @PreAuthorize(MANAGE)
    public Preview preview(@Valid @RequestBody PreviewRequest body) { return service.preview(body); }

    @PostMapping @PreAuthorize(MANAGE)
    public LetterResponse issue(@Valid @RequestBody IssueRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.issue(body, p.getUser());
    }

    @GetMapping @PreAuthorize(MANAGE)
    public List<LetterResponse> issued(@RequestParam(required = false) Long staffProfileId) { return service.issued(staffProfileId); }

    @GetMapping("/{id}/pdf") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> letterPdf(@PathVariable Long id) { return pdf(service.pdf(id)); }

    @PostMapping("/{id}/revoke") @PreAuthorize(MANAGE)
    public LetterResponse revoke(@PathVariable Long id, @Valid @RequestBody RevokeRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.revoke(id, body, p.getUser());
    }

    @GetMapping("/requests") @PreAuthorize(MANAGE)
    public List<RequestResponse> requests(@RequestParam(required = false) List<LetterRequestStatus> status) {
        return service.requests(status);
    }

    @PostMapping("/requests/{id}/decline") @PreAuthorize(MANAGE)
    public RequestResponse decline(@PathVariable Long id, @Valid @RequestBody DeclineRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.decline(id, body, p.getUser());
    }

    private static ResponseEntity<byte[]> pdf(LetterService.NamedPdf pdf) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(pdf.bytes());
    }
}
