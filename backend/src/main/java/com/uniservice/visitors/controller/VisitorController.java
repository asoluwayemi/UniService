package com.uniservice.visitors.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.visitors.dto.VisitorDtos.*;
import com.uniservice.visitors.service.VisitorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/**
 * Visitors. Paths carry only record ids and dates: names, phone numbers and visit codes are sent in request bodies,
 * so no visitor data ends up in URLs, browser history or server logs.
 */
@RestController
@RequestMapping("/api/visitors")
@RequiredArgsConstructor
public class VisitorController {

    private static final String DESK = "hasAuthority('VISITOR_DESK')";

    private final VisitorService service;

    // ---- staff: my visitors ----

    @GetMapping("/mine")
    public List<VisitResponse> mine(@RequestParam(defaultValue = "false") boolean past, @AuthenticationPrincipal UserPrincipal p) {
        return service.mine(p.getUser(), past);
    }

    @PostMapping("/mine")
    public VisitResponse register(@Valid @RequestBody VisitRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.register(body, p.getUser());
    }

    @PostMapping("/mine/{id}/cancel")
    public VisitResponse cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) { return service.cancel(id, p.getUser()); }

    @PostMapping("/mine/{id}/confirm")
    public VisitResponse confirm(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.decideWalkIn(id, true, p.getUser());
    }

    @PostMapping("/mine/{id}/decline")
    public VisitResponse decline(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.decideWalkIn(id, false, p.getUser());
    }

    @GetMapping("/mine/{id}/qr")
    public ResponseEntity<byte[]> qr(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return bytes(service.qrPng(id, p.getUser()), MediaType.IMAGE_PNG, null);
    }

    /** Host or desk: the photo taken at check-in. */
    @GetMapping("/entries/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        boolean desk = auth.getAuthorities().stream().anyMatch(a -> VisitorService.DESK.equals(a.getAuthority()));
        return bytes(service.entryPhoto(id, p.getUser(), desk), MediaType.IMAGE_JPEG, null);
    }

    // ---- desk ----

    @GetMapping("/desk/today") @PreAuthorize(DESK)
    public List<VisitResponse> today() { return service.expectedToday(); }

    @GetMapping("/desk/on-site") @PreAuthorize(DESK)
    public List<OnSiteResponse> onSite() { return service.onSite(); }

    @GetMapping("/desk/settings") @PreAuthorize(DESK)
    public DeskSettings settings() { return service.settings(); }

    @PostMapping("/desk/search") @PreAuthorize(DESK)
    public List<VisitResponse> search(@Valid @RequestBody SearchRequest body) { return service.search(body.query()); }

    @PostMapping("/desk/hosts") @PreAuthorize(DESK)
    public List<HostOption> hosts(@Valid @RequestBody SearchRequest body) { return service.hosts(body.query()); }

    @PostMapping("/desk/walk-ins") @PreAuthorize(DESK)
    public VisitResponse walkIn(@Valid @RequestBody WalkInRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.walkIn(body, p.getUser());
    }

    @PostMapping(value = "/desk/visits/{id}/check-in", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(DESK)
    public VisitResponse checkIn(@PathVariable Long id, @Valid @RequestPart("details") CheckInRequest details,
                                 @RequestPart(value = "photo", required = false) MultipartFile photo,
                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.checkIn(id, details, photo, p.getUser());
    }

    @PostMapping("/desk/entries/{id}/check-out") @PreAuthorize(DESK)
    public VisitResponse checkOut(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.checkOut(id, p.getUser());
    }

    @GetMapping("/desk/entries/{id}/badge") @PreAuthorize(DESK)
    public ResponseEntity<byte[]> badge(@PathVariable Long id) {
        VisitorService.NamedFile f = service.badge(id);
        return bytes(f.bytes(), MediaType.APPLICATION_PDF, f.fileName());
    }

    @GetMapping("/desk/report") @PreAuthorize(DESK)
    public Report report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(from, to);
    }

    @GetMapping("/desk/report.csv") @PreAuthorize(DESK)
    public ResponseEntity<byte[]> csv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return bytes(service.csv(from, to), new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8),
                "visitors-" + from + "-to-" + to + ".csv");
    }

    @GetMapping("/desk/denied") @PreAuthorize(DESK)
    public List<DeniedResponse> denied(@RequestParam(defaultValue = "false") boolean includeRemoved) {
        return service.deniedList(includeRemoved);
    }

    @PostMapping("/desk/denied") @PreAuthorize(DESK)
    public DeniedResponse addDenied(@Valid @RequestBody DeniedRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.addDenied(body, p.getUser());
    }

    @PostMapping("/desk/denied/{id}/remove") @PreAuthorize(DESK)
    public DeniedResponse removeDenied(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.removeDenied(id, p.getUser());
    }

    private static ResponseEntity<byte[]> bytes(byte[] body, MediaType type, String attachmentName) {
        ResponseEntity.BodyBuilder b = ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff");
        if (attachmentName != null) {
            b.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(attachmentName).build().toString());
        }
        return b.body(body);
    }
}
