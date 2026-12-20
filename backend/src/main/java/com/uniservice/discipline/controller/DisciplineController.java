package com.uniservice.discipline.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.discipline.dto.DisciplineDtos.*;
import com.uniservice.discipline.entity.CaseStatus;
import com.uniservice.discipline.entity.GrievanceStatus;
import com.uniservice.discipline.service.DisciplineService;
import com.uniservice.discipline.service.GrievanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/discipline")
@RequiredArgsConstructor
public class DisciplineController {
    private static final String MANAGE = "hasAuthority('DISCIPLINE_MANAGE') and @hrStepUp.verified(authentication)";
    private final DisciplineService cases;
    private final GrievanceService grievances;

    // ---- staff: my cases ----

    @GetMapping("/cases/mine")
    public List<CaseResponse> myCases(@AuthenticationPrincipal UserPrincipal p) { return cases.mine(p.getUser()); }

    @PostMapping("/cases/mine/{id}/respond")
    public CaseResponse respond(@PathVariable Long id, @Valid @RequestBody StatementRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.respond(id, r, p.getUser());
    }

    @PostMapping("/cases/mine/{id}/appeal")
    public CaseResponse appeal(@PathVariable Long id, @Valid @RequestBody StatementRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.appeal(id, r, p.getUser());
    }

    // ---- staff: my grievances ----

    @PostMapping("/grievances/mine")
    public GrievanceResponse submitGrievance(@Valid @RequestBody GrievanceRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return grievances.submit(r, p.getUser());
    }

    @GetMapping("/grievances/mine")
    public List<GrievanceResponse> myGrievances(@AuthenticationPrincipal UserPrincipal p) { return grievances.mine(p.getUser()); }

    @PostMapping("/grievances/mine/{id}/withdraw")
    public GrievanceResponse withdrawGrievance(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return grievances.withdraw(id, p.getUser());
    }

    // ---- HR: cases ----

    @GetMapping("/cases") @PreAuthorize(MANAGE)
    public List<CaseResponse> listCases(@RequestParam(required = false) CaseStatus status) { return cases.list(status); }

    @GetMapping("/cases/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public List<CaseResponse> staffCases(@PathVariable Long staffProfileId) { return cases.forStaff(staffProfileId); }

    @PostMapping("/cases/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public CaseResponse open(@PathVariable Long staffProfileId, @Valid @RequestBody OpenCaseRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.open(staffProfileId, r, p.getUser());
    }

    @PostMapping("/cases/{id}/hearing") @PreAuthorize(MANAGE)
    public CaseResponse hearing(@PathVariable Long id, @Valid @RequestBody HearingRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.scheduleHearing(id, r, p.getUser());
    }

    @PostMapping("/cases/{id}/decide") @PreAuthorize(MANAGE)
    public CaseResponse decide(@PathVariable Long id, @Valid @RequestBody DecisionRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.decide(id, r, p.getUser());
    }

    @PostMapping("/cases/{id}/appeal-decision") @PreAuthorize(MANAGE)
    public CaseResponse decideAppeal(@PathVariable Long id, @Valid @RequestBody AppealDecisionRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.decideAppeal(id, r, p.getUser());
    }

    @PostMapping("/cases/{id}/lift-suspension") @PreAuthorize(MANAGE)
    public CaseResponse liftSuspension(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return cases.liftSuspension(id, p.getUser());
    }

    @PostMapping("/cases/{id}/close") @PreAuthorize(MANAGE)
    public CaseResponse close(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) { return cases.close(id, p.getUser()); }

    @PostMapping("/cases/{id}/withdraw") @PreAuthorize(MANAGE)
    public CaseResponse withdraw(@PathVariable Long id, @Valid @RequestBody CommentRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return cases.withdraw(id, r, p.getUser());
    }

    // ---- HR: grievances ----

    @GetMapping("/grievances") @PreAuthorize(MANAGE)
    public List<GrievanceResponse> listGrievances(@RequestParam(required = false) GrievanceStatus status) { return grievances.list(status); }

    @PostMapping("/grievances/{id}/review") @PreAuthorize(MANAGE)
    public GrievanceResponse review(@PathVariable Long id, @Valid @RequestBody AssignRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return grievances.review(id, r, p.getUser());
    }

    @PostMapping("/grievances/{id}/resolve") @PreAuthorize(MANAGE)
    public GrievanceResponse resolve(@PathVariable Long id, @Valid @RequestBody ResolutionRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return grievances.resolve(id, r, p.getUser());
    }

    @PostMapping("/grievances/{id}/dismiss") @PreAuthorize(MANAGE)
    public GrievanceResponse dismiss(@PathVariable Long id, @Valid @RequestBody ResolutionRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return grievances.dismiss(id, r, p.getUser());
    }
}
