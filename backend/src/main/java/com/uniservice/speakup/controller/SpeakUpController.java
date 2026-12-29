package com.uniservice.speakup.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.speakup.dto.SpeakUpDtos.*;
import com.uniservice.speakup.service.SpeakUpService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Named reporting (any signed-in staff) and case handling (SPEAKUP_HANDLE with step-up). */
@RestController
@RequestMapping("/api/speak-up")
@RequiredArgsConstructor
public class SpeakUpController {

    static final String HANDLE = "hasAuthority('" + SpeakUpService.HANDLE + "') and @hrStepUp.verified(authentication)";

    private final SpeakUpService service;

    // ---- reporters ----

    @PostMapping("/mine")
    public ReporterView submit(@Valid @RequestBody SubmitRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.submit(body, p.getUser());
    }

    @GetMapping("/mine")
    public List<ReporterView> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/{id}/messages")
    public ReporterView reply(@PathVariable Long id, @Valid @RequestBody MessageRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.messageAsReporter(id, body.body(), p.getUser());
    }

    // ---- handlers ----

    @GetMapping("/cases") @PreAuthorize(HANDLE)
    public HandlerQueue queue(@AuthenticationPrincipal UserPrincipal p, HttpServletRequest request) {
        return service.queue(p.getUser(), request.getRemoteAddr());
    }

    @GetMapping("/cases/{id}") @PreAuthorize(HANDLE)
    public HandlerView view(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, HttpServletRequest request) {
        return service.view(id, p.getUser(), request.getRemoteAddr());
    }

    @GetMapping("/cases/{id}/handler-options") @PreAuthorize(HANDLE)
    public List<PersonView> handlerOptions(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.handlerOptions(id, p.getUser());
    }

    @PostMapping("/cases/{id}/assign") @PreAuthorize(HANDLE)
    public HandlerView assign(@PathVariable Long id, @Valid @RequestBody AssignRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.assign(id, body.handlerUserId(), p.getUser());
    }

    @PostMapping("/cases/{id}/status") @PreAuthorize(HANDLE)
    public HandlerView status(@PathVariable Long id, @Valid @RequestBody StatusRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.changeStatus(id, body, p.getUser());
    }

    @PostMapping("/cases/{id}/notes") @PreAuthorize(HANDLE)
    public HandlerView note(@PathVariable Long id, @Valid @RequestBody NoteRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.addNote(id, body.body(), p.getUser());
    }

    @PostMapping("/cases/{id}/messages") @PreAuthorize(HANDLE)
    public HandlerView message(@PathVariable Long id, @Valid @RequestBody MessageRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.messageReporter(id, body.body(), p.getUser());
    }
}
