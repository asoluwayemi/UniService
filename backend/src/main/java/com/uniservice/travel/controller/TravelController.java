package com.uniservice.travel.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.travel.dto.TravelDtos.*;
import com.uniservice.travel.entity.TravelStatus;
import com.uniservice.travel.service.TravelService;
import jakarta.validation.Valid;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/travel")
@RequiredArgsConstructor
public class TravelController {

    private static final String MANAGE = "hasAuthority('TRAVEL_MANAGE') and @hrStepUp.verified(authentication)";

    private final TravelService service;
    private final FileStorageService storage;

    // ---- traveller ----

    @GetMapping("/mine")
    public List<TravelResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    /** The request as a JSON part named {@code data}, with an optional supporting document named {@code file}. */
    @PostMapping(value = "/mine", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TravelResponse create(@Valid @RequestPart("data") TravelInput data,
                                 @RequestPart(value = "file", required = false) MultipartFile file,
                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.create(p.getUser(), data, file);
    }

    @PostMapping("/mine/{id}/withdraw")
    public TravelResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    @PostMapping(value = "/mine/{id}/report", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TravelResponse report(@PathVariable Long id, @RequestParam String summary, @RequestParam BigDecimal actualCost,
                                 @RequestParam(required = false) MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.submitReport(id, p.getUser(), summary, actualCost, file);
    }

    // ---- head of unit ----

    @GetMapping("/queue")
    public List<TravelResponse> queue(@AuthenticationPrincipal UserPrincipal p) { return service.headQueue(p.getUser()); }

    @PostMapping("/queue/{id}/decide")
    public TravelResponse headDecide(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.headDecide(id, body, p.getUser());
    }

    // ---- anyone who may see the request ----

    @GetMapping("/{id}")
    public TravelResponse get(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.get(id, p.getUser(), manager(p));
    }

    @GetMapping("/{id}/document")
    public ResponseEntity<Resource> document(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.file(id, false, p.getUser(), manager(p)));
    }

    @GetMapping("/{id}/report-document")
    public ResponseEntity<Resource> reportDocument(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.file(id, true, p.getUser(), manager(p)));
    }

    // ---- HR / finance ----

    @GetMapping("/manage") @PreAuthorize(MANAGE)
    public ManageList manage(@RequestParam(required = false) TravelStatus status,
                             @RequestParam(required = false) Long unitId,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.manage(status, unitId, from, to);
    }

    @GetMapping("/manage/overdue-reports") @PreAuthorize(MANAGE)
    public List<TravelResponse> overdue() { return service.overdueReports(); }

    @GetMapping("/manage/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.units(); }

    @PostMapping("/manage/{id}/decide") @PreAuthorize(MANAGE)
    public TravelResponse finalDecide(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.finalDecide(id, body, p.getUser());
    }

    private static boolean manager(UserPrincipal p) {
        return p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("TRAVEL_MANAGE"));
    }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
