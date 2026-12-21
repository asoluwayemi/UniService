package com.uniservice.committees.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.committees.dto.CommitteeDtos.*;
import com.uniservice.committees.service.CommitteeService;
import com.uniservice.hr.security.HrStepUpGuard;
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

import java.util.List;

/**
 * The committee register is for HR (COMMITTEE_MANAGE with a verified HR session). Meetings are also open to each
 * committee's secretary, and reading a committee to its members; the service checks those per committee.
 */
@RestController
@RequestMapping("/api/committees")
@RequiredArgsConstructor
public class CommitteeController {

    private static final String MANAGE = "hasAuthority('COMMITTEE_MANAGE') and @hrStepUp.verified(authentication)";

    private final CommitteeService service;
    private final FileStorageService storage;
    private final HrStepUpGuard stepUp;

    // ---- anyone signed in (checked per committee) ----

    @GetMapping("/mine")
    public MyCommittees mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/{id}")
    public CommitteeDetail detail(@PathVariable Long id, Authentication auth) {
        return service.detail(id, user(auth), manager(auth));
    }

    @GetMapping("/meetings/{id}")
    public MeetingView meeting(@PathVariable Long id, Authentication auth) {
        return service.meeting(id, user(auth), manager(auth));
    }

    @PostMapping("/{id}/meetings")
    public MeetingView schedule(@PathVariable Long id, @Valid @RequestBody MeetingRequest body, Authentication auth) {
        return service.schedule(id, body, user(auth), manager(auth));
    }

    @PutMapping("/meetings/{id}")
    public MeetingView updateMeeting(@PathVariable Long id, @Valid @RequestBody MeetingRequest body, Authentication auth) {
        return service.updateMeeting(id, body, user(auth), manager(auth));
    }

    @PostMapping("/meetings/{id}/cancel")
    public MeetingView cancel(@PathVariable Long id, Authentication auth) {
        return service.cancel(id, user(auth), manager(auth));
    }

    @PutMapping("/meetings/{id}/minutes")
    public MeetingView minutes(@PathVariable Long id, @Valid @RequestBody MinutesRequest body, Authentication auth) {
        return service.recordMinutes(id, body, user(auth), manager(auth));
    }

    @PostMapping(value = "/meetings/{id}/minutes-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MeetingView uploadMinutes(@PathVariable Long id, @RequestParam("file") MultipartFile file, Authentication auth) {
        return service.uploadMinutesFile(id, file, user(auth), manager(auth));
    }

    @DeleteMapping("/meetings/{id}/minutes-file")
    public MeetingView removeMinutes(@PathVariable Long id, Authentication auth) {
        return service.removeMinutesFile(id, user(auth), manager(auth));
    }

    @GetMapping("/meetings/{id}/minutes-file")
    public ResponseEntity<Resource> minutesFile(@PathVariable Long id, Authentication auth) {
        StoredDocument doc = service.minutesFile(id, user(auth), manager(auth));
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }

    @PutMapping("/meetings/{id}/attendance")
    public MeetingView attendance(@PathVariable Long id, @Valid @RequestBody AttendanceRequest body, Authentication auth) {
        return service.recordAttendance(id, body, user(auth), manager(auth));
    }

    @PostMapping("/meetings/{id}/actions")
    public MeetingView addAction(@PathVariable Long id, @Valid @RequestBody ActionRequest body, Authentication auth) {
        return service.addAction(id, body, user(auth), manager(auth));
    }

    @PutMapping("/actions/{id}")
    public MeetingView updateAction(@PathVariable Long id, @Valid @RequestBody ActionRequest body, Authentication auth) {
        return service.updateAction(id, body, user(auth), manager(auth));
    }

    @DeleteMapping("/actions/{id}")
    public MeetingView deleteAction(@PathVariable Long id, Authentication auth) {
        return service.deleteAction(id, user(auth), manager(auth));
    }

    @PostMapping("/actions/{id}/done")
    public ActionView done(@PathVariable Long id, Authentication auth) {
        return service.markDone(id, user(auth), manager(auth));
    }

    @PostMapping("/actions/{id}/reopen")
    public ActionView reopen(@PathVariable Long id, Authentication auth) {
        return service.reopen(id, user(auth), manager(auth));
    }

    // ---- HR ----

    @GetMapping @PreAuthorize(MANAGE)
    public List<CommitteeSummary> list() { return service.list(); }

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @GetMapping("/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.units(); }

    @GetMapping("/terms-ending") @PreAuthorize(MANAGE)
    public List<TermEnding> termsEnding() { return service.termsEnding(); }

    @PostMapping @PreAuthorize(MANAGE)
    public CommitteeDetail create(@Valid @RequestBody CommitteeRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/{id}") @PreAuthorize(MANAGE)
    public CommitteeDetail update(@PathVariable Long id, @Valid @RequestBody CommitteeRequest body,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @PostMapping("/{id}/dissolve") @PreAuthorize(MANAGE)
    public CommitteeDetail dissolve(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.dissolve(id, p.getUser());
    }

    @PostMapping("/{id}/members") @PreAuthorize(MANAGE)
    public CommitteeDetail addMember(@PathVariable Long id, @Valid @RequestBody MemberRequest body,
                                     @AuthenticationPrincipal UserPrincipal p) {
        return service.addMember(id, body, p.getUser());
    }

    @PutMapping("/members/{id}") @PreAuthorize(MANAGE)
    public CommitteeDetail updateMember(@PathVariable Long id, @Valid @RequestBody MemberRequest body,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.updateMember(id, body, p.getUser());
    }

    @PostMapping("/members/{id}/end") @PreAuthorize(MANAGE)
    public CommitteeDetail endMember(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.endMember(id, p.getUser());
    }

    private static com.uniservice.auth.entity.User user(Authentication auth) {
        return ((UserPrincipal) auth.getPrincipal()).getUser();
    }

    /** HR with the committee permission and a verified HR session manages every committee. */
    private boolean manager(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> "COMMITTEE_MANAGE".equals(a.getAuthority()))
                && stepUp.verified(auth);
    }
}
