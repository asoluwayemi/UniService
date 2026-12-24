package com.uniservice.retirement.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.benefits.dto.BenefitsDtos.PensionAccountRequest;
import com.uniservice.benefits.dto.BenefitsDtos.PensionAccountResponse;
import com.uniservice.retirement.dto.RetirementDtos.*;
import com.uniservice.retirement.entity.ChecklistItem;
import com.uniservice.retirement.service.RetirementService;
import com.uniservice.separation.dto.SeparationDtos.SeparationResponse;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/retirement")
@RequiredArgsConstructor
public class RetirementController {
    private static final String MANAGE = "hasAuthority('RETIREMENT_MANAGE') and @hrStepUp.verified(authentication)";
    private final RetirementService service;

    // ---- staff ----

    /** My retirement; {@code annualReturn} (percent) and {@code balance} (latest RSA statement) change the projection. */
    @GetMapping("/mine")
    public RetirementSummary mine(@RequestParam(required = false) BigDecimal annualReturn,
                                  @RequestParam(required = false) BigDecimal balance,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.mine(p.getUser(), annualReturn, balance);
    }

    @PutMapping("/mine/checklist/{item}")
    public RetirementSummary tick(@PathVariable ChecklistItem item, @RequestBody ChecklistUpdateRequest r,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.tick(p.getUser(), item, r.done());
    }

    @PostMapping(value = "/mine/checklist/{item}/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RetirementSummary upload(@PathVariable ChecklistItem item, @RequestParam("file") MultipartFile file,
                                    @AuthenticationPrincipal UserPrincipal p) {
        return service.upload(p.getUser(), item, file);
    }

    // ---- HR ----

    @GetMapping("/ahead") @PreAuthorize(MANAGE)
    public RetirementsAhead ahead(@RequestParam(defaultValue = "12") int months,
                                  @RequestParam(required = false) Long orgUnitId,
                                  @RequestParam(required = false) StaffCategory category) {
        return service.ahead(months, orgUnitId, category);
    }

    @GetMapping("/ahead.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> aheadCsv(@RequestParam(defaultValue = "12") int months,
                                           @RequestParam(required = false) Long orgUnitId,
                                           @RequestParam(required = false) StaffCategory category) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"retirements-next-" + months + "-months.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(service.aheadCsv(months, orgUnitId, category));
    }

    @GetMapping("/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public RetirementSummary forStaff(@PathVariable Long staffProfileId) {
        return service.forStaff(staffProfileId);
    }

    @PutMapping("/staff/{staffProfileId}/pension") @PreAuthorize(MANAGE)
    public PensionAccountResponse savePension(@PathVariable Long staffProfileId, @Valid @RequestBody PensionAccountRequest r,
                                              @AuthenticationPrincipal UserPrincipal p) {
        return service.savePension(staffProfileId, r, p.getUser());
    }

    @PostMapping("/staff/{staffProfileId}/start-case") @PreAuthorize(MANAGE)
    public SeparationResponse startCase(@PathVariable Long staffProfileId, @Valid @RequestBody(required = false) StartCaseRequest r,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.startCase(staffProfileId, r, p.getUser());
    }
}
