package com.uniservice.unions.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.unions.dto.UnionDtos.*;
import com.uniservice.unions.service.UnionService;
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
@RequestMapping("/api/unions")
@RequiredArgsConstructor
public class UnionController {

    private static final String MANAGE = "hasAuthority('UNION_MANAGE') and @hrStepUp.verified(authentication)";

    private final UnionService service;

    // ---- staff ----

    @GetMapping("/mine")
    public MyUnion mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/join")
    public MembershipResponse join(@Valid @RequestBody JoinRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.join(body, p.getUser());
    }

    @PostMapping("/mine/leave")
    public MembershipResponse leave(@Valid @RequestBody(required = false) LeaveRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.leave(body, p.getUser());
    }

    // ---- HR / payroll ----

    @GetMapping @PreAuthorize(MANAGE)
    public List<UnionResponse> unions() { return service.listUnions(); }

    @PostMapping @PreAuthorize(MANAGE)
    public UnionResponse createUnion(@Valid @RequestBody UnionRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.createUnion(body, p.getUser());
    }

    @PutMapping("/{id}") @PreAuthorize(MANAGE)
    public UnionResponse updateUnion(@PathVariable Long id, @Valid @RequestBody UnionRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.updateUnion(id, body, p.getUser());
    }

    @PostMapping("/{id}/rates") @PreAuthorize(MANAGE)
    public UnionResponse addRate(@PathVariable Long id, @Valid @RequestBody RateRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.addRate(id, body, p.getUser());
    }

    @DeleteMapping("/rates/{rateId}") @PreAuthorize(MANAGE)
    public UnionResponse removeRate(@PathVariable Long rateId, @AuthenticationPrincipal UserPrincipal p) {
        return service.removeRate(rateId, p.getUser());
    }

    @GetMapping("/members") @PreAuthorize(MANAGE)
    public List<MembershipResponse> members() { return service.listMembers(); }

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @PostMapping("/members") @PreAuthorize(MANAGE)
    public MembershipResponse enrol(@Valid @RequestBody EnrolRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.enrolStaff(body, p.getUser());
    }

    @PostMapping("/members/{id}/exit") @PreAuthorize(MANAGE)
    public MembershipResponse exit(@PathVariable Long id, @Valid @RequestBody ExitRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.exitMember(id, body, p.getUser());
    }

    @GetMapping("/remittance") @PreAuthorize(MANAGE)
    public Remittance remittance(@RequestParam String period, @RequestParam(required = false) Long unionId) {
        return service.remittance(period, unionId);
    }

    @GetMapping("/remittance.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> remittanceCsv(@RequestParam String period, @RequestParam(required = false) Long unionId) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("union-dues-" + period.replaceAll("[^0-9-]", "") + ".csv").build().toString())
                .body(service.remittanceCsv(period, unionId));
    }
}
