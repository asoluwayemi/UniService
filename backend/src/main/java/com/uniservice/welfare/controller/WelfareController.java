package com.uniservice.welfare.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.welfare.dto.WelfareDtos.*;
import com.uniservice.welfare.service.WelfareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/welfare")
@RequiredArgsConstructor
public class WelfareController {

    private static final String MANAGE = "hasAuthority('WELFARE_MANAGE') and @hrStepUp.verified(authentication)";

    private final WelfareService service;
    private final FileStorageService storage;

    // ---- staff ----

    @GetMapping("/mine")
    public MyWelfare mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    /** The request as a JSON part named {@code data}, with an optional supporting document named {@code file}. */
    @PostMapping(value = "/mine", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public WelfareResponse submit(@Valid @RequestPart("data") RequestInput data,
                                  @RequestPart(value = "file", required = false) MultipartFile file,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.submit(data, file, p.getUser());
    }

    @PostMapping("/mine/{id}/cancel")
    public WelfareResponse cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, p.getUser());
    }

    @GetMapping("/mine/{id}/document")
    public ResponseEntity<Resource> myDocument(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.document(id, p.getUser(), false));
    }

    // ---- welfare officer ----

    @GetMapping("/requests") @PreAuthorize(MANAGE)
    public List<WelfareResponse> list() { return service.list(); }

    @PostMapping(value = "/requests", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public WelfareResponse raiseFor(@Valid @RequestPart("data") RequestInput data,
                                    @RequestPart(value = "file", required = false) MultipartFile file,
                                    @AuthenticationPrincipal UserPrincipal p) {
        return service.raiseFor(data, file, p.getUser());
    }

    @PostMapping("/requests/{id}/approve") @PreAuthorize(MANAGE)
    public WelfareResponse approve(@PathVariable Long id, @Valid @RequestBody ApproveInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.approve(id, body, p.getUser());
    }

    @PostMapping("/requests/{id}/decline") @PreAuthorize(MANAGE)
    public WelfareResponse decline(@PathVariable Long id, @Valid @RequestBody DeclineInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.decline(id, body, p.getUser());
    }

    @PostMapping("/requests/{id}/paid") @PreAuthorize(MANAGE)
    public WelfareResponse paid(@PathVariable Long id, @Valid @RequestBody PaymentInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordPayment(id, body, p.getUser());
    }

    @GetMapping("/requests/{id}/document") @PreAuthorize(MANAGE)
    public ResponseEntity<Resource> document(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.document(id, p.getUser(), true));
    }

    @GetMapping("/amounts") @PreAuthorize(MANAGE)
    public List<AmountResponse> amounts() { return service.listAmounts(); }

    @PutMapping("/amounts") @PreAuthorize(MANAGE)
    public List<AmountResponse> setAmounts(@Valid @RequestBody AmountsInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.setAmounts(body, p.getUser());
    }

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
