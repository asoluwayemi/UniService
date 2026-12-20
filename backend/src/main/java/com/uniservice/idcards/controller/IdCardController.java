package com.uniservice.idcards.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.idcards.dto.IdCardDtos.*;
import com.uniservice.idcards.entity.IdCardRequestReason;
import com.uniservice.idcards.entity.IdCardRequestStatus;
import com.uniservice.idcards.service.IdCardService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/id-cards")
@RequiredArgsConstructor
public class IdCardController {

    private static final String MANAGE = "hasAuthority('ID_CARD_MANAGE') and @hrStepUp.verified(authentication)";

    private final IdCardService service;

    // ---- anyone: check a card ----

    @GetMapping("/verify/{code}")
    public Verification verify(@PathVariable String code) { return service.verify(code); }

    @GetMapping("/verify/{code}/photo")
    public ResponseEntity<byte[]> verifyPhoto(@PathVariable String code) { return jpeg(service.verifyPhoto(code)); }

    // ---- staff ----

    @GetMapping("/mine")
    public MyCards mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/mine/photo")
    public ResponseEntity<byte[]> myPhoto(@AuthenticationPrincipal UserPrincipal p) { return jpeg(service.myPhoto(p.getUser())); }

    @PostMapping(value = "/mine/requests", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RequestResponse request(@RequestParam IdCardRequestReason reason,
                                   @RequestParam(required = false) String note,
                                   @RequestParam(required = false) MultipartFile photo,
                                   @AuthenticationPrincipal UserPrincipal p) {
        if (note != null && note.length() > 500) throw new IllegalArgumentException("Keep the note to 500 characters");
        return service.request(p.getUser(), reason, note, photo);
    }

    @PostMapping("/mine/requests/{id}/cancel")
    public RequestResponse cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @GetMapping("/staff/{staffId}/photo") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> photo(@PathVariable Long staffId) { return jpeg(service.photo(staffId)); }

    @PostMapping(value = "/staff/{staffId}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public ResponseEntity<Void> uploadPhoto(@PathVariable Long staffId, @RequestParam("file") MultipartFile file) {
        service.uploadPhoto(staffId, file);
        return ResponseEntity.noContent().build();
    }

    @GetMapping @PreAuthorize(MANAGE)
    public List<CardResponse> list(@RequestParam(required = false) Long staffProfileId) { return service.list(staffProfileId); }

    @PostMapping @PreAuthorize(MANAGE)
    public CardResponse issue(@Valid @RequestBody IssueRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.issue(body, p.getUser());
    }

    @GetMapping("/{id}/pdf") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        IdCardService.NamedPdf pdf = service.pdf(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(pdf.bytes());
    }

    @PostMapping("/{id}/end") @PreAuthorize(MANAGE)
    public CardResponse end(@PathVariable Long id, @Valid @RequestBody EndRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.endCard(id, body, p.getUser());
    }

    @GetMapping("/requests") @PreAuthorize(MANAGE)
    public List<RequestResponse> requests(@RequestParam(required = false) List<IdCardRequestStatus> status) {
        return service.requests(status);
    }

    @GetMapping("/requests/{id}/photo") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> requestPhoto(@PathVariable Long id) { return jpeg(service.requestPhoto(id)); }

    @PostMapping("/requests/{id}/decline") @PreAuthorize(MANAGE)
    public RequestResponse decline(@PathVariable Long id, @Valid @RequestBody DeclineRequest body,
                                   @AuthenticationPrincipal UserPrincipal p) {
        return service.decline(id, body.reason(), p.getUser());
    }

    private static ResponseEntity<byte[]> jpeg(byte[] bytes) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(bytes);
    }
}
