package com.uniservice.medical.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.medical.dto.MedicalDtos.*;
import com.uniservice.medical.service.MedicalAccess;
import com.uniservice.medical.service.MedicalService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/medical")
@RequiredArgsConstructor
public class MedicalController {

    /** Medical staff only: anything that writes or reveals clinical detail. */
    private static final String CLINICAL = "hasAuthority('MEDICAL_MANAGE') and @hrStepUp.verified(authentication)";
    /** Medical staff or HR; the service trims what HR gets. */
    private static final String MEDICAL_OR_HR = "hasAnyAuthority('MEDICAL_MANAGE','ROLE_HR_ADMIN') and @hrStepUp.verified(authentication)";

    private final MedicalService service;

    // ---- staff: my health ----

    @GetMapping("/mine")
    public MedicalFile mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/dependants")
    public DependantChangeResponse addDependant(@Valid @RequestBody DependantInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.requestAddDependant(p.getUser(), body);
    }

    @PostMapping("/mine/dependants/{id}/remove")
    public DependantChangeResponse removeDependant(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.requestRemoveDependant(p.getUser(), id);
    }

    @PostMapping("/mine/dependant-requests/{id}/cancel")
    public DependantChangeResponse cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancelDependantRequest(p.getUser(), id);
    }

    // ---- medical staff and HR ----

    @GetMapping("/staff") @PreAuthorize(MEDICAL_OR_HR)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @GetMapping("/staff/{staffId}") @PreAuthorize(MEDICAL_OR_HR)
    public MedicalFile staffFile(@PathVariable Long staffId, Authentication auth, @AuthenticationPrincipal UserPrincipal p,
                                 HttpServletRequest request) {
        return service.staffFile(staffId, p.getUser(), access(auth), request.getRemoteAddr());
    }

    @PutMapping("/staff/{staffId}/insurance") @PreAuthorize(MEDICAL_OR_HR)
    public EnrolmentResponse saveInsurance(@PathVariable Long staffId, @Valid @RequestBody SaveEnrolment body, Authentication auth) {
        return service.saveEnrolment(staffId, body, access(auth));
    }

    @GetMapping("/fitness/due") @PreAuthorize(MEDICAL_OR_HR)
    public List<DueCheck> due(Authentication auth) { return service.dueChecks(access(auth)); }

    @PostMapping("/fitness") @PreAuthorize(CLINICAL)
    public FitnessCheckResponse recordCheck(@Valid @RequestBody RecordFitnessCheck body, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordFitnessCheck(body, p.getUser());
    }

    @PostMapping("/sick-notes") @PreAuthorize(CLINICAL)
    public SickNoteResponse recordSickNote(@Valid @RequestBody RecordSickNote body, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordSickNote(body, p.getUser());
    }

    @PostMapping("/sick-notes/{id}/leave") @PreAuthorize(CLINICAL)
    public SickNoteResponse recordAsLeave(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordSickNoteAsLeave(id, p.getUser());
    }

    @GetMapping("/dependant-requests") @PreAuthorize(MEDICAL_OR_HR)
    public List<DependantChangeResponse> dependantRequests(Authentication auth) {
        return service.pendingDependantRequests(access(auth));
    }

    @PostMapping("/dependant-requests/{id}/approve") @PreAuthorize(MEDICAL_OR_HR)
    public DependantChangeResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) DecisionRequest body,
                                           Authentication auth, @AuthenticationPrincipal UserPrincipal p) {
        return service.decideDependantRequest(id, true, body == null ? null : body.comment(), p.getUser(), access(auth));
    }

    @PostMapping("/dependant-requests/{id}/decline") @PreAuthorize(MEDICAL_OR_HR)
    public DependantChangeResponse decline(@PathVariable Long id, @Valid @RequestBody DecisionRequest body,
                                           Authentication auth, @AuthenticationPrincipal UserPrincipal p) {
        return service.decideDependantRequest(id, false, body.comment(), p.getUser(), access(auth));
    }

    static MedicalAccess access(Authentication auth) {
        Set<String> authorities = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        return MedicalAccess.of(authorities);
    }
}
