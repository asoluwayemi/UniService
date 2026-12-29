package com.uniservice.speakup.controller;

import com.uniservice.speakup.dto.SpeakUpDtos.*;
import com.uniservice.speakup.service.SpeakUpService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * Anonymous whistleblowing. Callers must be signed in (so only staff can report), but these handlers never read who
 * they are, and the audit log skips this path ({@code AuditInterceptor}). The reference and access code travel in the
 * request body, never in the URL.
 */
@RestController
@RequestMapping(AnonymousSpeakUpController.PATH)
@RequiredArgsConstructor
public class AnonymousSpeakUpController {

    public static final String PATH = "/api/speak-up/anonymous";

    private final SpeakUpService service;

    @PostMapping
    public AnonymousReceipt submit(@Valid @RequestBody SubmitRequest body) { return service.submitAnonymous(body); }

    @PostMapping("/view")
    public ReporterView view(@Valid @RequestBody AccessRequest body) { return service.anonymousView(body); }

    @PostMapping("/messages")
    public ReporterView message(@Valid @RequestBody AnonymousMessageRequest body) { return service.messageAsAnonymous(body); }
}
