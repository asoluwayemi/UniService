package com.uniservice.housing.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.housing.dto.HousingDtos.*;
import com.uniservice.housing.service.HousingService;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/housing")
@RequiredArgsConstructor
public class HousingController {

    private static final String MANAGE = "hasAuthority('HOUSING_MANAGE') and @hrStepUp.verified(authentication)";

    private final HousingService service;
    private final FileStorageService storage;

    // ---- staff ----

    @GetMapping("/mine")
    public MyHousing mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/application")
    public ApplicationResponse apply(@Valid @RequestBody ApplicationRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.apply(body, p.getUser());
    }

    @PostMapping("/mine/application/withdraw")
    public ApplicationResponse withdraw(@AuthenticationPrincipal UserPrincipal p) { return service.withdraw(p.getUser()); }

    /** The request as a JSON part named {@code data}, with an optional photo named {@code file}. */
    @PostMapping(value = "/mine/maintenance", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MaintenanceResponse report(@Valid @RequestPart("data") MaintenanceInput data,
                                      @RequestPart(value = "file", required = false) MultipartFile file,
                                      @AuthenticationPrincipal UserPrincipal p) {
        return service.report(data, file, p.getUser());
    }

    @GetMapping("/mine/maintenance/{id}/photo")
    public ResponseEntity<Resource> myPhoto(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.photo(id, p.getUser(), false));
    }

    // ---- housing officer ----

    @GetMapping("/summary") @PreAuthorize(MANAGE)
    public Summary summary() { return service.summary(); }

    @GetMapping("/units") @PreAuthorize(MANAGE)
    public List<UnitResponse> units() { return service.listUnits(); }

    @PostMapping("/units") @PreAuthorize(MANAGE)
    public UnitResponse createUnit(@Valid @RequestBody UnitRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.createUnit(body, p.getUser());
    }

    @PutMapping("/units/{id}") @PreAuthorize(MANAGE)
    public UnitResponse updateUnit(@PathVariable Long id, @Valid @RequestBody UnitRequest body,
                                   @AuthenticationPrincipal UserPrincipal p) {
        return service.updateUnit(id, body, p.getUser());
    }

    @DeleteMapping("/units/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> deleteUnit(@PathVariable Long id) {
        service.deleteUnit(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/units/{id}/history") @PreAuthorize(MANAGE)
    public List<AllocationResponse> unitHistory(@PathVariable Long id) { return service.unitHistory(id); }

    @GetMapping("/waiting-list") @PreAuthorize(MANAGE)
    public WaitingList waitingList() { return service.waitingList(); }

    @PostMapping("/applications/{id}/remove") @PreAuthorize(MANAGE)
    public ApplicationResponse remove(@PathVariable Long id, @Valid @RequestBody RemoveRequest body,
                                      @AuthenticationPrincipal UserPrincipal p) {
        return service.removeFromList(id, body, p.getUser());
    }

    @GetMapping("/allocations") @PreAuthorize(MANAGE)
    public List<AllocationResponse> allocations() { return service.listAllocations(); }

    @PostMapping("/allocations") @PreAuthorize(MANAGE)
    public AllocationResponse allocate(@Valid @RequestBody AllocateRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.allocate(body, p.getUser());
    }

    @PostMapping("/allocations/{id}/vacate") @PreAuthorize(MANAGE)
    public AllocationResponse vacate(@PathVariable Long id, @Valid @RequestBody VacateRequest body,
                                     @AuthenticationPrincipal UserPrincipal p) {
        return service.vacate(id, body, p.getUser());
    }

    @GetMapping("/maintenance") @PreAuthorize(MANAGE)
    public List<MaintenanceResponse> maintenance() { return service.listMaintenance(); }

    @PutMapping("/maintenance/{id}") @PreAuthorize(MANAGE)
    public MaintenanceResponse updateMaintenance(@PathVariable Long id, @Valid @RequestBody MaintenanceUpdate body,
                                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.updateMaintenance(id, body, p.getUser());
    }

    @GetMapping("/maintenance/{id}/photo") @PreAuthorize(MANAGE)
    public ResponseEntity<Resource> photo(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return download(service.photo(id, p.getUser(), true));
    }

    private ResponseEntity<Resource> download(StoredDocument doc) {
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }
}
