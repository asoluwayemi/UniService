package com.uniservice.bulkmessages.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.bulkmessages.dto.BulkMessageDtos.*;
import com.uniservice.bulkmessages.service.BulkMessageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Bulk emails and SMS from HR. Every endpoint needs BULK_MESSAGE_SEND and a fresh HR step-up. */
@RestController
@RequestMapping("/api/bulk-messages")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('BULK_MESSAGE_SEND') and @hrStepUp.verified(authentication)")
public class BulkMessageController {

    private final BulkMessageService service;

    @GetMapping("/settings")
    public Settings settings() { return service.settings(); }

    @GetMapping("/units")
    public List<UnitOption> units() { return service.units(); }

    @GetMapping("/staff")
    public List<StaffOption> staff(@RequestParam(defaultValue = "") String q) { return service.searchStaff(q); }

    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AttachmentInfo attach(@RequestParam("file") MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.uploadAttachment(file, p.getUser());
    }

    @PostMapping("/preview")
    public Preview preview(@Valid @RequestBody ComposeRequest body) { return service.preview(body); }

    @PostMapping
    public MessageSummary send(@Valid @RequestBody ComposeRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.send(body, p.getUser());
    }

    @GetMapping
    public List<MessageSummary> list() { return service.list(); }

    @GetMapping("/{id}")
    public MessageDetail detail(@PathVariable Long id) { return service.detail(id); }

    @PostMapping("/{id}/retry")
    public MessageSummary retry(@PathVariable Long id) { return service.retryFailed(id); }

    @PostMapping("/{id}/cancel")
    public MessageSummary cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, p.getUser());
    }
}
