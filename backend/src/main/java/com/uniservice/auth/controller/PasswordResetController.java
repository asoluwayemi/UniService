package com.uniservice.auth.controller;

import com.uniservice.auth.dto.PasswordResetDtos.*;
import com.uniservice.auth.service.PasswordResetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Public endpoints (no sign-in) for resetting a forgotten password by email. */
@RestController
@RequestMapping("/api/auth/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {

    static final String REQUEST_ACCEPTED =
            "If that account exists and has an email address, a reset link is on its way. Check your inbox and spam folder.";

    private final PasswordResetService service;

    @GetMapping("/available")
    public ResetAvailability available() {
        return new ResetAvailability(service.available());
    }

    @PostMapping("/request")
    public ResponseEntity<ResetMessage> request(@Valid @RequestBody ResetRequest request) {
        if (!service.available()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ResetMessage("Password reset by email is not set up. Contact the HR or ICT help desk."));
        }
        service.requestReset(request.identifier());
        return ResponseEntity.accepted().body(new ResetMessage(REQUEST_ACCEPTED));
    }

    @PostMapping("/confirm")
    public ResetMessage confirm(@Valid @RequestBody ResetConfirm request) {
        service.resetPassword(request.token(), request.newPassword());
        return new ResetMessage("Your password has been changed. You can sign in with it now.");
    }
}
