package com.uniservice.cooperative.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.cooperative.dto.CooperativeDtos.*;
import com.uniservice.cooperative.service.CooperativeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/cooperative")
@RequiredArgsConstructor
public class CooperativeController {

    private static final String MANAGE = "hasAuthority('COOPERATIVE_MANAGE') and @hrStepUp.verified(authentication)";

    private final CooperativeService service;

    // ---- members ----

    @GetMapping("/mine")
    public MyCooperative mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/join")
    public MembershipResponse join(@Valid @RequestBody JoinRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.join(body, p.getUser());
    }

    @PostMapping("/mine/memberships/{id}/cancel")
    public MembershipResponse cancelApplication(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancelApplication(id, p.getUser());
    }

    @PostMapping("/mine/memberships/{id}/change-amount")
    public RequestResponse changeAmount(@PathVariable Long id, @Valid @RequestBody ChangeAmountRequest body,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.changeAmount(id, body, p.getUser());
    }

    @PostMapping("/mine/memberships/{id}/withdraw")
    public RequestResponse withdraw(@PathVariable Long id, @Valid @RequestBody WithdrawalRequest body,
                                    @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, body, p.getUser());
    }

    @PostMapping("/mine/requests/{id}/cancel")
    public RequestResponse cancelRequest(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancelRequest(id, p.getUser());
    }

    @PostMapping("/mine/memberships/{id}/loans")
    public LoanResponse applyForLoan(@PathVariable Long id, @Valid @RequestBody LoanApplication body,
                                     @AuthenticationPrincipal UserPrincipal p) {
        return service.applyForLoan(id, body, p.getUser());
    }

    @PostMapping("/mine/loans/{id}/cancel")
    public LoanResponse cancelLoan(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancelLoan(id, p.getUser());
    }

    @PostMapping("/mine/guarantees/{id}")
    public LoanResponse answerGuarantee(@PathVariable Long id, @Valid @RequestBody GuarantorAnswer body,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.answerGuarantee(id, body, p.getUser());
    }

    // ---- cooperative officer ----

    @GetMapping("/societies") @PreAuthorize(MANAGE)
    public List<SocietyResponse> societies() { return service.listSocieties(); }

    @PostMapping("/societies") @PreAuthorize(MANAGE)
    public SocietyResponse createSociety(@Valid @RequestBody SocietyRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.createSociety(body, p.getUser());
    }

    @PutMapping("/societies/{id}") @PreAuthorize(MANAGE)
    public SocietyResponse updateSociety(@PathVariable Long id, @Valid @RequestBody SocietyRequest body,
                                         @AuthenticationPrincipal UserPrincipal p) {
        return service.updateSociety(id, body, p.getUser());
    }

    @GetMapping("/members") @PreAuthorize(MANAGE)
    public List<MembershipResponse> members() { return service.listMembers(); }

    @GetMapping("/members/{id}") @PreAuthorize(MANAGE)
    public MembershipDetail member(@PathVariable Long id) { return service.memberDetail(id); }

    @PostMapping("/members/{id}/approve") @PreAuthorize(MANAGE)
    public MembershipResponse approveMember(@PathVariable Long id, @Valid @RequestBody(required = false) DecisionRequest body,
                                            @AuthenticationPrincipal UserPrincipal p) {
        return service.approveMembership(id, body, p.getUser());
    }

    @PostMapping("/members/{id}/decline") @PreAuthorize(MANAGE)
    public MembershipResponse declineMember(@PathVariable Long id, @Valid @RequestBody DeclineRequest body,
                                            @AuthenticationPrincipal UserPrincipal p) {
        return service.declineMembership(id, body, p.getUser());
    }

    @GetMapping("/requests") @PreAuthorize(MANAGE)
    public List<RequestResponse> requests() { return service.listRequests(); }

    @PostMapping("/requests/{id}/approve") @PreAuthorize(MANAGE)
    public RequestResponse approveRequest(@PathVariable Long id, @Valid @RequestBody(required = false) DecisionRequest body,
                                          @AuthenticationPrincipal UserPrincipal p) {
        return service.approveRequest(id, body, p.getUser());
    }

    @PostMapping("/requests/{id}/decline") @PreAuthorize(MANAGE)
    public RequestResponse declineRequest(@PathVariable Long id, @Valid @RequestBody DeclineRequest body,
                                          @AuthenticationPrincipal UserPrincipal p) {
        return service.declineRequest(id, body, p.getUser());
    }

    @PostMapping("/requests/{id}/paid") @PreAuthorize(MANAGE)
    public RequestResponse recordPayment(@PathVariable Long id, @Valid @RequestBody PaymentRequest body,
                                         @AuthenticationPrincipal UserPrincipal p) {
        return service.recordPayment(id, body, p.getUser());
    }

    @GetMapping("/loans") @PreAuthorize(MANAGE)
    public List<LoanResponse> loans() { return service.listLoans(); }

    @PostMapping("/loans/{id}/approve") @PreAuthorize(MANAGE)
    public LoanResponse approveLoan(@PathVariable Long id, @Valid @RequestBody(required = false) DecisionRequest body,
                                    @AuthenticationPrincipal UserPrincipal p) {
        return service.approveLoan(id, body, p.getUser());
    }

    @PostMapping("/loans/{id}/decline") @PreAuthorize(MANAGE)
    public LoanResponse declineLoan(@PathVariable Long id, @Valid @RequestBody DeclineRequest body,
                                    @AuthenticationPrincipal UserPrincipal p) {
        return service.declineLoan(id, body, p.getUser());
    }

    @GetMapping("/contributions") @PreAuthorize(MANAGE)
    public Contributions contributions(@RequestParam String period,
                                       @RequestParam(required = false) Long societyId) {
        return service.contributions(period, societyId);
    }

    @GetMapping("/contributions.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> contributionsCsv(@RequestParam String period,
                                                   @RequestParam(required = false) Long societyId) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("cooperative-contributions-" + period + ".csv").build().toString())
                .body(service.contributionsCsv(period, societyId));
    }
}
