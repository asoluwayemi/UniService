package com.uniservice.onboarding.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.onboarding.dto.OnboardingDtos.*;
import com.uniservice.onboarding.entity.ChecklistStatus;
import com.uniservice.onboarding.service.OnboardingService;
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

@RestController
@RequestMapping("/api/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

    private static final String MANAGE = "hasAuthority('ONBOARDING_MANAGE') and @hrStepUp.verified(authentication)";

    private final OnboardingService service;
    private final FileStorageService storage;
    private final HrStepUpGuard stepUp;

    // ---- the new hire ----

    @GetMapping("/mine")
    public List<ChecklistDetail> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/pack/{itemId}")
    public ResponseEntity<Resource> packDocument(@PathVariable Long itemId, Authentication auth) {
        return download(service.packDocument(itemId, principal(auth).getUser(), isHr(auth)));
    }

    // ---- task owners (and the new hire's own tasks) ----

    @GetMapping("/tasks")
    public List<TaskResponse> myTasks(Authentication auth) {
        return service.myTasks(principal(auth).getUser(), false);
    }

    @PostMapping("/tasks/{id}/complete")
    public TaskResponse complete(@PathVariable Long id, @Valid @RequestBody(required = false) CompleteInput body, Authentication auth) {
        return service.complete(id, body, principal(auth).getUser(), isHr(auth));
    }

    @PostMapping("/tasks/{id}/reopen")
    public TaskResponse reopen(@PathVariable Long id, Authentication auth) {
        return service.reopen(id, principal(auth).getUser(), isHr(auth));
    }

    // ---- HR ----

    @GetMapping("/admin/tasks") @PreAuthorize(MANAGE)
    public List<TaskResponse> hrTasks(@AuthenticationPrincipal UserPrincipal p) { return service.myTasks(p.getUser(), true); }

    @GetMapping("/admin/checklists") @PreAuthorize(MANAGE)
    public List<ChecklistSummary> checklists(@RequestParam(required = false) ChecklistStatus status) {
        return service.listChecklists(status);
    }

    @GetMapping("/admin/checklists/{id}") @PreAuthorize(MANAGE)
    public ChecklistDetail checklist(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.checklist(id, p.getUser());
    }

    @PostMapping("/admin/checklists") @PreAuthorize(MANAGE)
    public ChecklistDetail start(@Valid @RequestBody StartInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.start(body, p.getUser());
    }

    @PostMapping("/admin/checklists/{id}/tasks") @PreAuthorize(MANAGE)
    public ChecklistDetail addTask(@PathVariable Long id, @Valid @RequestBody AdHocTaskInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.addTask(id, body, p.getUser());
    }

    @PostMapping("/admin/checklists/{id}/cancel") @PreAuthorize(MANAGE)
    public ChecklistDetail cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, p.getUser());
    }

    @GetMapping("/admin/templates") @PreAuthorize(MANAGE)
    public List<TemplateResponse> templates() { return service.listTemplates(); }

    @PostMapping("/admin/templates") @PreAuthorize(MANAGE)
    public TemplateResponse createTemplate(@Valid @RequestBody TemplateInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.createTemplate(body, p.getUser());
    }

    @PutMapping("/admin/templates/{id}") @PreAuthorize(MANAGE)
    public TemplateResponse updateTemplate(@PathVariable Long id, @Valid @RequestBody TemplateInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.updateTemplate(id, body, p.getUser());
    }

    @DeleteMapping("/admin/templates/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> deleteTemplate(@PathVariable Long id) {
        service.deleteTemplate(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/templates/{id}/links") @PreAuthorize(MANAGE)
    public TemplateResponse addLink(@PathVariable Long id, @Valid @RequestBody LinkInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.addLink(id, body, p.getUser());
    }

    @PostMapping(value = "/admin/templates/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize(MANAGE)
    public TemplateResponse addDocument(@PathVariable Long id, @RequestParam(value = "title", required = false) String title,
                                        @RequestPart("file") MultipartFile file, @AuthenticationPrincipal UserPrincipal p) {
        return service.addDocument(id, title, file, p.getUser());
    }

    @DeleteMapping("/admin/templates/{id}/pack/{itemId}") @PreAuthorize(MANAGE)
    public TemplateResponse removePackItem(@PathVariable Long id, @PathVariable Long itemId, @AuthenticationPrincipal UserPrincipal p) {
        return service.removePackItem(id, itemId, p.getUser());
    }

    @GetMapping("/admin/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @GetMapping("/admin/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.unitOptions(); }

    // ---- helpers ----

    /** HR acts on any task, but only in verified (step-up) mode, as for every other HR screen. */
    private boolean isHr(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> OnboardingService.MANAGE.equals(a.getAuthority()))
                && stepUp.verified(auth);
    }

    private static UserPrincipal principal(Authentication auth) {
        return (UserPrincipal) auth.getPrincipal();
    }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
