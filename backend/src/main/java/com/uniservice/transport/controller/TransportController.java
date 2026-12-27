package com.uniservice.transport.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.TransportStatus;
import com.uniservice.transport.service.FleetService;
import com.uniservice.transport.service.TransportReportService;
import com.uniservice.transport.service.TransportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/transport")
@RequiredArgsConstructor
public class TransportController {

    private static final String MANAGE = "hasAuthority('TRANSPORT_MANAGE') and @hrStepUp.verified(authentication)";

    private final TransportService service;
    private final FleetService fleet;
    private final TransportReportService reports;
    private final FileStorageService storage;
    private final HrStepUpGuard stepUp;

    // ---- requester ----

    @GetMapping("/me")
    public Me me(@AuthenticationPrincipal UserPrincipal p) { return service.me(p.getUser()); }

    @GetMapping("/mine")
    public List<TransportResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine")
    public TransportResponse create(@Valid @RequestBody RequestInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(p.getUser(), body);
    }

    @PostMapping("/mine/{id}/withdraw")
    public TransportResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    // ---- head of unit ----

    @GetMapping("/queue")
    public List<TransportResponse> queue(@AuthenticationPrincipal UserPrincipal p) { return service.headQueue(p.getUser()); }

    @PostMapping("/queue/{id}/decide")
    public TransportResponse headDecide(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.headDecide(id, body, p.getUser());
    }

    // ---- driver (or the officer) ----

    @GetMapping("/trips")
    public List<TransportResponse> myTrips(@AuthenticationPrincipal UserPrincipal p) { return service.myTrips(p.getUser()); }

    @PostMapping("/trips/{id}/start")
    public TransportResponse start(@PathVariable Long id, @Valid @RequestBody StartTripInput body,
                                   @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return service.startTrip(id, body, p.getUser(), manager(p, auth));
    }

    @PostMapping("/trips/{id}/finish")
    public TransportResponse finish(@PathVariable Long id, @Valid @RequestBody FinishTripInput body,
                                    @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return service.finishTrip(id, body, p.getUser(), manager(p, auth));
    }

    @PostMapping(value = "/trips/{id}/fuel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TransportResponse fuel(@PathVariable Long id,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate boughtOn,
                                  @RequestParam BigDecimal litres, @RequestParam BigDecimal amount,
                                  @RequestParam(required = false) MultipartFile file,
                                  @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return service.addFuel(id, boughtOn, litres, amount, file, p.getUser(), manager(p, auth));
    }

    // ---- anyone who may see the request ----

    @GetMapping("/{id}")
    public TransportResponse get(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return service.get(id, p.getUser(), manager(p, auth));
    }

    @GetMapping("/{id}/fuel/{fuelId}/receipt")
    public ResponseEntity<Resource> receipt(@PathVariable Long id, @PathVariable Long fuelId,
                                            @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        StoredDocument doc = service.receipt(id, fuelId, p.getUser(), manager(p, auth));
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }

    // ---- transport officer: requests ----

    @GetMapping("/manage/requests") @PreAuthorize(MANAGE)
    public List<TransportResponse> manage(@RequestParam(required = false) TransportStatus status,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.manage(status, from, to);
    }

    @GetMapping("/manage/requests/{id}/suggestions") @PreAuthorize(MANAGE)
    public Suggestions suggestions(@PathVariable Long id) { return service.suggestions(id); }

    @PostMapping("/manage/requests/{id}/assign") @PreAuthorize(MANAGE)
    public TransportResponse assign(@PathVariable Long id, @Valid @RequestBody AssignInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.assign(id, body, p.getUser());
    }

    @PostMapping("/manage/requests/{id}/reject") @PreAuthorize(MANAGE)
    public TransportResponse reject(@PathVariable Long id, @Valid @RequestBody ReasonInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.officerReject(id, body, p.getUser());
    }

    @PostMapping("/manage/requests/{id}/cancel") @PreAuthorize(MANAGE)
    public TransportResponse cancel(@PathVariable Long id, @Valid @RequestBody ReasonInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, body, p.getUser());
    }

    @GetMapping("/manage/board") @PreAuthorize(MANAGE)
    public Board board(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return service.board(weekStart);
    }

    @GetMapping("/manage/reports") @PreAuthorize(MANAGE)
    public Report report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.report(from, to);
    }

    @GetMapping("/manage/reports.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> reportCsv(@RequestParam(defaultValue = "vehicles") String kind,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("transport-" + kind + ".csv").build().toString())
                .body(reports.csv(kind, from, to));
    }

    // ---- transport officer: fleet ----

    @GetMapping("/manage/alerts") @PreAuthorize(MANAGE)
    public List<Alert> alerts() { return fleet.alerts(); }

    @GetMapping("/manage/options") @PreAuthorize(MANAGE)
    public FleetOptions options() { return fleet.options(); }

    @GetMapping("/manage/vehicles") @PreAuthorize(MANAGE)
    public List<VehicleResponse> vehicles() { return fleet.vehicles(); }

    @PostMapping("/manage/vehicles") @PreAuthorize(MANAGE)
    public VehicleResponse createVehicle(@Valid @RequestBody VehicleInput body) { return fleet.createVehicle(body); }

    @PutMapping("/manage/vehicles/{id}") @PreAuthorize(MANAGE)
    public VehicleResponse updateVehicle(@PathVariable Long id, @Valid @RequestBody VehicleInput body) { return fleet.updateVehicle(id, body); }

    @GetMapping("/manage/vehicles/{id}/maintenance") @PreAuthorize(MANAGE)
    public List<MaintenanceResponse> maintenance(@PathVariable Long id) { return fleet.maintenance(id); }

    @PostMapping("/manage/vehicles/{id}/maintenance") @PreAuthorize(MANAGE)
    public MaintenanceResponse addMaintenance(@PathVariable Long id, @Valid @RequestBody MaintenanceInput body, @AuthenticationPrincipal UserPrincipal p) {
        return fleet.addMaintenance(id, body, p.getUser());
    }

    @GetMapping("/manage/drivers") @PreAuthorize(MANAGE)
    public List<DriverResponse> drivers() { return fleet.drivers(); }

    @PostMapping("/manage/drivers") @PreAuthorize(MANAGE)
    public DriverResponse createDriver(@Valid @RequestBody DriverInput body) { return fleet.createDriver(body); }

    @PutMapping("/manage/drivers/{id}") @PreAuthorize(MANAGE)
    public DriverResponse updateDriver(@PathVariable Long id, @Valid @RequestBody DriverInput body) { return fleet.updateDriver(id, body); }

    private boolean manager(UserPrincipal p, Authentication auth) {
        return p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("TRANSPORT_MANAGE")) && stepUp.verified(auth);
    }
}
