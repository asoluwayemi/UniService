package com.uniservice.helpdesk.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.helpdesk.dto.HelpdeskDtos.*;
import com.uniservice.helpdesk.entity.HelpdeskCategory;
import com.uniservice.helpdesk.entity.TicketStatus;
import com.uniservice.helpdesk.service.HelpdeskService;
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
@RequestMapping("/api/helpdesk")
@RequiredArgsConstructor
public class HelpdeskController {

    private static final String MANAGE = "hasAuthority('HELPDESK_MANAGE') and @hrStepUp.verified(authentication)";

    private final HelpdeskService service;
    private final FileStorageService storage;

    // ---- staff ----

    @GetMapping("/mine")
    public List<TicketSummary> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    /** The ticket as a JSON part named {@code data}, with an optional attachment named {@code file}. */
    @PostMapping(value = "/mine", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TicketDetail create(@Valid @RequestPart("data") TicketInput data,
                               @RequestPart(value = "file", required = false) MultipartFile file,
                               @AuthenticationPrincipal UserPrincipal p) {
        return service.create(p.getUser(), data, file);
    }

    @GetMapping("/mine/{id}")
    public TicketDetail myTicket(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.myTicket(id, p.getUser());
    }

    @PostMapping(value = "/mine/{id}/reply", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TicketDetail reply(@PathVariable Long id, @RequestParam String message,
                              @RequestParam(required = false) MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.staffReply(id, p.getUser(), message, file);
    }

    @PostMapping("/mine/{id}/confirm")
    public TicketDetail confirm(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.confirm(id, p.getUser());
    }

    @PostMapping("/mine/{id}/reopen")
    public TicketDetail reopen(@PathVariable Long id, @Valid @RequestBody ReopenInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.reopen(id, p.getUser(), body.reason());
    }

    @GetMapping("/mine/attachments/{messageId}")
    public ResponseEntity<Resource> myAttachment(@PathVariable Long messageId, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.attachment(messageId, p.getUser(), false));
    }

    // ---- HR ----

    @GetMapping("/manage") @PreAuthorize(MANAGE)
    public List<TicketSummary> queue(@RequestParam(required = false) TicketStatus status,
                                     @RequestParam(required = false) HelpdeskCategory category,
                                     @RequestParam(required = false) Long assigneeId,
                                     @RequestParam(defaultValue = "false") boolean unassigned,
                                     @RequestParam(defaultValue = "false") boolean overdue,
                                     @AuthenticationPrincipal UserPrincipal p) {
        return service.queue(p.getUser(), status, category, assigneeId, unassigned, overdue);
    }

    @GetMapping("/manage/officers") @PreAuthorize(MANAGE)
    public List<Officer> officers() { return service.officers(); }

    @GetMapping("/manage/targets") @PreAuthorize(MANAGE)
    public List<ServiceTarget> targets() { return service.serviceTargets(); }

    @PutMapping("/manage/targets") @PreAuthorize(MANAGE)
    public List<ServiceTarget> updateTargets(@Valid @RequestBody TargetsInput body) { return service.updateTargets(body.targets()); }

    @GetMapping("/manage/report") @PreAuthorize(MANAGE)
    public Report report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(from, to);
    }

    @GetMapping("/manage/{id}") @PreAuthorize(MANAGE)
    public TicketDetail manageTicket(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.manageTicket(id, p.getUser());
    }

    @PostMapping("/manage/{id}/assign") @PreAuthorize(MANAGE)
    public TicketDetail assign(@PathVariable Long id, @RequestBody AssignInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.assign(id, body.assigneeId(), p.getUser());
    }

    @PostMapping("/manage/{id}/priority") @PreAuthorize(MANAGE)
    public TicketDetail priority(@PathVariable Long id, @Valid @RequestBody PriorityInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.setPriority(id, body.priority(), p.getUser());
    }

    @PostMapping(value = "/manage/{id}/reply", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public TicketDetail hrReply(@PathVariable Long id, @RequestParam String message,
                                @RequestParam(defaultValue = "false") boolean waitingOnStaff,
                                @RequestParam(required = false) MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.hrReply(id, p.getUser(), message, waitingOnStaff, file);
    }

    @PostMapping(value = "/manage/{id}/note", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public TicketDetail note(@PathVariable Long id, @RequestParam String message,
                             @RequestParam(required = false) MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.note(id, p.getUser(), message, file);
    }

    @PostMapping("/manage/{id}/resolve") @PreAuthorize(MANAGE)
    public TicketDetail resolve(@PathVariable Long id, @Valid @RequestBody ResolveInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.resolve(id, p.getUser(), body.message());
    }

    @GetMapping("/manage/attachments/{messageId}") @PreAuthorize(MANAGE)
    public ResponseEntity<Resource> attachment(@PathVariable Long messageId, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.attachment(messageId, p.getUser(), true));
    }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
