package com.uniservice.research.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.research.dto.ResearchDtos.*;
import com.uniservice.research.service.GrantService;
import com.uniservice.research.service.PublicationService;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Research grants &amp; publications. Staff keep their own publications and grants ("My research"); the research
 * office (RESEARCH_MANAGE after step-up) verifies publications, sets grant reporting dates and reads the totals.
 */
@RestController
@RequestMapping("/api/research")
@RequiredArgsConstructor
public class ResearchController {

    private static final String MANAGE = "hasAuthority('RESEARCH_MANAGE') and @hrStepUp.verified(authentication)";

    private final PublicationService publications;
    private final GrantService grants;
    private final FileStorageService storage;
    private final HrStepUpGuard stepUp;

    // ---- my publications ----

    @GetMapping("/publications/mine")
    public List<PublicationView> myPublications(@AuthenticationPrincipal UserPrincipal p) { return publications.mine(p.getUser()); }

    @PostMapping("/publications")
    public PublicationView addPublication(@Valid @RequestBody PublicationInput in, @AuthenticationPrincipal UserPrincipal p) {
        return publications.create(p.getUser(), in);
    }

    @PutMapping("/publications/{id}")
    public PublicationView updatePublication(@PathVariable Long id, @Valid @RequestBody PublicationInput in, @AuthenticationPrincipal UserPrincipal p) {
        return publications.update(id, p.getUser(), in);
    }

    @DeleteMapping("/publications/{id}")
    public ResponseEntity<Void> deletePublication(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        publications.delete(id, p.getUser());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/publications/{id}/profile")
    public PublicationView showOnProfile(@PathVariable Long id, @RequestBody Visibility in, @AuthenticationPrincipal UserPrincipal p) {
        return publications.setShowOnProfile(id, p.getUser(), in.show());
    }

    @PostMapping(value = "/publications/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportPreview previewImport(@RequestParam("file") MultipartFile file, @AuthenticationPrincipal UserPrincipal p) throws IOException {
        return publications.previewImport(p.getUser(), file.getBytes(), file.getOriginalFilename());
    }

    @PostMapping("/publications/import")
    public ImportResult saveImport(@Valid @RequestBody ImportSave in, @AuthenticationPrincipal UserPrincipal p) {
        return publications.saveImport(p.getUser(), in.publications());
    }

    @GetMapping("/staff")
    public List<StaffOption> staff() { return publications.staffOptions(); }

    /** Verified publications a staff member chose to show on their profile. */
    @GetMapping("/profile/{staffProfileId}/publications")
    public List<PublicationView> profilePublications(@PathVariable Long staffProfileId) { return publications.onProfile(staffProfileId); }

    /** The applicant's verified publications since their last promotion, for the promotion assessment. */
    @GetMapping("/promotions/{applicationId}/publications")
    public PromotionOutput promotionOutput(@PathVariable Long applicationId, @AuthenticationPrincipal UserPrincipal p) {
        boolean canManage = p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PROMOTION_MANAGE"));
        return publications.promotionOutput(applicationId, p.getUser(), canManage);
    }

    // ---- my grants ----

    @GetMapping("/grants/mine")
    public List<GrantView> myGrants(@AuthenticationPrincipal UserPrincipal p) { return grants.mine(p.getUser()); }

    @PostMapping("/grants")
    public GrantView addGrant(@Valid @RequestBody GrantInput in, @AuthenticationPrincipal UserPrincipal p) { return grants.create(p.getUser(), in); }

    @PutMapping("/grants/{id}")
    public GrantView updateGrant(@PathVariable Long id, @Valid @RequestBody GrantInput in, @AuthenticationPrincipal UserPrincipal p) {
        return grants.update(id, p.getUser(), in);
    }

    @DeleteMapping("/grants/{id}")
    public ResponseEntity<Void> deleteGrant(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        grants.delete(id, p.getUser());
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/grants/{id}/reports/{reportId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GrantView submitReport(@PathVariable Long id, @PathVariable Long reportId,
                                  @RequestParam(value = "summary", required = false) String summary,
                                  @RequestParam(value = "file", required = false) MultipartFile file,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return grants.submitReport(id, reportId, p.getUser(), summary, file);
    }

    @GetMapping("/grants/{id}/reports/{reportId}/file")
    public ResponseEntity<Resource> reportFile(@PathVariable Long id, @PathVariable Long reportId,
                                               @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return download(grants.reportFile(id, reportId, p.getUser(), office(p, auth)));
    }

    // ---- research office ----

    @GetMapping("/office/publications") @PreAuthorize(MANAGE)
    public List<PublicationView> allPublications(@RequestParam(required = false) Boolean verified) { return publications.all(verified); }

    @PostMapping("/office/publications/{id}/verify") @PreAuthorize(MANAGE)
    public PublicationView verify(@PathVariable Long id, @RequestBody VerifyInput in, @AuthenticationPrincipal UserPrincipal p) {
        return publications.verify(id, in.verified(), p.getUser());
    }

    @GetMapping("/office/publications/stats") @PreAuthorize(MANAGE)
    public PublicationStats publicationStats() { return publications.stats(); }

    @GetMapping("/office/publications.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> publicationsCsv() { return csv(publications.csv(), "publications.csv"); }

    @GetMapping("/office/grants") @PreAuthorize(MANAGE)
    public List<GrantView> allGrants() { return grants.all(); }

    @GetMapping("/office/grants/totals") @PreAuthorize(MANAGE)
    public GrantTotals totals(@RequestParam(required = false) Integer year) { return grants.totals(year); }

    @GetMapping("/office/grants.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> grantsCsv() { return csv(grants.csv(), "research-grants.csv"); }

    @PostMapping("/office/grants/{id}/reports") @PreAuthorize(MANAGE)
    public GrantView addReportDate(@PathVariable Long id, @Valid @RequestBody ReportDateInput in) { return grants.addReportDate(id, in); }

    @DeleteMapping("/office/grants/{id}/reports/{reportId}") @PreAuthorize(MANAGE)
    public GrantView removeReportDate(@PathVariable Long id, @PathVariable Long reportId) { return grants.removeReportDate(id, reportId); }

    private boolean office(UserPrincipal p, Authentication auth) {
        return p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(GrantService.MANAGE)) && stepUp.verified(auth);
    }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        return ResponseEntity.ok()
                .contentType(doc.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(doc.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }

    private static ResponseEntity<byte[]> csv(String body, String name) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(body.getBytes(StandardCharsets.UTF_8));
    }
}
