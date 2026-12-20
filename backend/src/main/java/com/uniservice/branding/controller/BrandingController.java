package com.uniservice.branding.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.dto.BrandingDtos.BrandingRequest;
import com.uniservice.branding.dto.BrandingDtos.Logo;
import com.uniservice.branding.service.BrandingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

/** Reading the branding is public (the sign-in page needs it); changing it is for system administrators. */
@RestController
@RequestMapping("/api/branding")
@RequiredArgsConstructor
public class BrandingController {

    private static final String ADMIN = "hasRole('SYSTEM_ADMIN')";

    private final BrandingService service;

    @GetMapping
    public Branding branding() { return service.branding(); }

    @GetMapping("/logo")
    public ResponseEntity<byte[]> logo() {
        Logo logo = service.logo();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(logo.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .body(logo.bytes());
    }

    @PutMapping @PreAuthorize(ADMIN)
    public Branding update(@Valid @RequestBody BrandingRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.update(body, p.getUser());
    }

    @PostMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(ADMIN)
    public Branding uploadLogo(@RequestParam("file") MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.uploadLogo(file, p.getUser());
    }

    @DeleteMapping("/logo") @PreAuthorize(ADMIN)
    public Branding removeLogo(@AuthenticationPrincipal UserPrincipal p) {
        return service.removeLogo(p.getUser());
    }
}
