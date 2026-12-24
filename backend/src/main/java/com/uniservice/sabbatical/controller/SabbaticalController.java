package com.uniservice.sabbatical.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.sabbatical.dto.SabbaticalDtos.*;
import com.uniservice.sabbatical.entity.SabbaticalKind;
import com.uniservice.sabbatical.entity.SabbaticalStatus;
import com.uniservice.sabbatical.service.SabbaticalService;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/sabbatical")
@RequiredArgsConstructor
public class SabbaticalController {

    private static final String MANAGE = "hasAuthority('SABBATICAL_MANAGE') and @hrStepUp.verified(authentication)";
    private static final String STAFF_RECORD = "(hasAuthority('SABBATICAL_MANAGE') or hasAuthority('STAFF_READ')) and @hrStepUp.verified(authentication)";

    private final SabbaticalService service;
    private final FileStorageService storage;

    // ---- applicant ----

    @GetMapping("/eligibility")
    public Eligibility eligibility(@AuthenticationPrincipal UserPrincipal p) { return service.eligibility(p.getUser()); }

    @GetMapping("/mine")
    public List<ApplicationResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/mine/bonds")
    public List<ServiceBond> myBonds(@AuthenticationPrincipal UserPrincipal p) { return service.myBondsOwed(p.getUser()); }

    /** The application as a JSON part named {@code data}, with an optional supporting document named {@code file}. */
    @PostMapping(value = "/mine", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApplicationResponse apply(@Valid @RequestPart("data") ApplicationInput data,
                                     @RequestPart(value = "file", required = false) MultipartFile file,
                                     @AuthenticationPrincipal UserPrincipal p) {
        return service.apply(p.getUser(), data, file);
    }

    @PostMapping("/mine/{id}/withdraw")
    public ApplicationResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    @PostMapping(value = "/mine/{id}/reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApplicationResponse report(@PathVariable Long id, @RequestParam String summary,
                                      @RequestParam(required = false) MultipartFile file,
                                      @RequestParam(required = false) MultipartFile hostReport,
                                      @AuthenticationPrincipal UserPrincipal p) {
        return service.submitReport(id, p.getUser(), summary, file, hostReport);
    }

    // ---- head of department / dean ----

    @GetMapping("/queue")
    public List<ApplicationResponse> queue(@AuthenticationPrincipal UserPrincipal p) { return service.reviewQueue(p.getUser()); }

    @PostMapping("/queue/{id}/decide")
    public ApplicationResponse review(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.review(id, body, p.getUser());
    }

    // ---- anyone who may see the application ----

    @GetMapping("/{id}")
    public ApplicationResponse get(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.get(id, p.getUser(), manager(p));
    }

    @GetMapping("/{id}/files/{kind}")
    public ResponseEntity<Resource> file(@PathVariable Long id, @PathVariable String kind,
                                         @RequestParam(required = false) Long reportId, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.file(id, kind, reportId, p.getUser(), manager(p)));
    }

    // ---- appointments & promotions / HR ----

    @GetMapping("/manage") @PreAuthorize(MANAGE)
    public ManageList manage(@RequestParam(required = false) SabbaticalStatus status,
                             @RequestParam(required = false) SabbaticalKind kind) {
        return service.manage(status, kind);
    }

    @PostMapping("/manage/{id}/decide") @PreAuthorize(MANAGE)
    public ApplicationResponse finalDecide(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.finalDecide(id, body, p.getUser());
    }

    @PostMapping(value = "/manage/{id}/bond", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public ApplicationResponse bond(@PathVariable Long id,
                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate signedOn,
                                    @RequestParam(required = false) MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordBond(id, signedOn, file, p.getUser());
    }

    @PostMapping("/manage/{id}/resumption") @PreAuthorize(MANAGE)
    public ApplicationResponse resumption(@PathVariable Long id, @Valid @RequestBody ResumptionInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordResumption(id, body.resumptionDate(), p.getUser());
    }

    @GetMapping("/staff/{staffProfileId}/bonds") @PreAuthorize(STAFF_RECORD)
    public List<ServiceBond> staffBonds(@PathVariable Long staffProfileId) { return service.bondsOwed(staffProfileId); }

    private static boolean manager(UserPrincipal p) {
        return p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("SABBATICAL_MANAGE"));
    }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
