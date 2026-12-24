package com.uniservice.teaching.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.hr.security.HrStepUpGuard;
import com.uniservice.teaching.dto.TeachingDtos.*;
import com.uniservice.teaching.service.TeachingAccess;
import com.uniservice.teaching.service.TeachingLoadService;
import com.uniservice.teaching.service.TeachingSetupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Teaching load &amp; timetable. Setting up sessions, semesters and norms is for the academic planning office
 * (TEACHING_MANAGE after step-up). Department endpoints check in the service that the caller heads the department
 * (or is its dean, for reading); the planning office may act for any department.
 */
@RestController
@RequestMapping("/api/teaching")
@RequiredArgsConstructor
public class TeachingController {

    private static final String MANAGE = "hasAuthority('TEACHING_MANAGE') and @hrStepUp.verified(authentication)";

    private final TeachingSetupService setup;
    private final TeachingLoadService load;
    private final TeachingAccess access;
    private final HrStepUpGuard stepUp;

    // ---- scope and reference data ----

    @GetMapping("/scope")
    public TeachingScope scope(@AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return access.scope(p.getUser(), manager(p, auth));
    }

    @GetMapping("/semesters")
    public List<SemesterResponse> semesters() { return setup.listSemesters(); }

    @GetMapping("/norms")
    public List<NormResponse> norms() { return setup.norms(); }

    // ---- planning office ----

    @GetMapping("/sessions") @PreAuthorize(MANAGE)
    public List<SessionResponse> sessions() { return setup.listSessions(); }

    @PostMapping("/sessions") @PreAuthorize(MANAGE)
    public SessionResponse createSession(@Valid @RequestBody SessionInput in) { return setup.createSession(in); }

    @PutMapping("/sessions/{id}") @PreAuthorize(MANAGE)
    public SessionResponse updateSession(@PathVariable Long id, @Valid @RequestBody SessionInput in) { return setup.updateSession(id, in); }

    @PostMapping("/sessions/{id}/semesters") @PreAuthorize(MANAGE)
    public SemesterResponse addSemester(@PathVariable Long id, @Valid @RequestBody SemesterInput in) { return setup.addSemester(id, in); }

    @PutMapping("/semesters/{id}") @PreAuthorize(MANAGE)
    public SemesterResponse updateSemester(@PathVariable Long id, @Valid @RequestBody SemesterInput in) { return setup.updateSemester(id, in); }

    @PostMapping("/semesters/{id}/current") @PreAuthorize(MANAGE)
    public SemesterResponse makeCurrent(@PathVariable Long id) { return setup.makeCurrent(id); }

    @PutMapping("/norms") @PreAuthorize(MANAGE)
    public List<NormResponse> updateNorms(@Valid @RequestBody NormsInput in) { return setup.updateNorms(in); }

    @GetMapping("/rollup")
    public RollUp rollUp(@RequestParam(required = false) Long semesterId, @RequestParam(required = false) Long facultyId,
                         @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.rollUp(semesterId, facultyId, p.getUser(), manager(p, auth));
    }

    @GetMapping("/rollup.csv")
    public ResponseEntity<byte[]> rollUpCsv(@RequestParam(required = false) Long semesterId, @RequestParam(required = false) Long facultyId,
                                            @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return file(load.rollUpCsv(semesterId, facultyId, p.getUser(), manager(p, auth)), "teaching-load-rollup.csv", "text/csv");
    }

    // ---- department catalogue ----

    @GetMapping("/departments/{id}/courses")
    public List<CourseResponse> courses(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return setup.courses(id, p.getUser(), manager(p, auth));
    }

    @PostMapping("/departments/{id}/courses")
    public CourseResponse addCourse(@PathVariable Long id, @Valid @RequestBody CourseInput in, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return setup.addCourse(id, in, p.getUser(), manager(p, auth));
    }

    @PutMapping("/courses/{id}")
    public CourseResponse updateCourse(@PathVariable Long id, @Valid @RequestBody CourseInput in, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return setup.updateCourse(id, in, p.getUser(), manager(p, auth));
    }

    @PostMapping(value = "/departments/{id}/courses/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importCourses(@PathVariable Long id, @RequestParam("file") MultipartFile file,
                                      @AuthenticationPrincipal UserPrincipal p, Authentication auth) throws IOException {
        return setup.importCourses(id, file.getBytes(), p.getUser(), manager(p, auth));
    }

    @GetMapping("/courses/template.csv")
    public ResponseEntity<byte[]> template() { return file(setup.courseTemplate(), "course-catalogue-template.csv", "text/csv"); }

    // ---- department semester: offerings, load and timetable ----

    @GetMapping("/departments/{id}/offerings")
    public List<OfferingResponse> offerings(@PathVariable Long id, @RequestParam(required = false) Long semesterId,
                                            @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.offerings(id, semesterId, p.getUser(), manager(p, auth));
    }

    @PostMapping("/departments/{id}/offerings")
    public OfferingResponse offer(@PathVariable Long id, @RequestParam(required = false) Long semesterId, @Valid @RequestBody OfferingInput in,
                                  @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.offer(id, semesterId, in, p.getUser(), manager(p, auth));
    }

    @PutMapping("/offerings/{id}")
    public OfferingResponse reassign(@PathVariable Long id, @Valid @RequestBody AssignmentInput in,
                                     @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.reassign(id, in, p.getUser(), manager(p, auth));
    }

    @DeleteMapping("/offerings/{id}")
    public ResponseEntity<Void> withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        load.withdraw(id, p.getUser(), manager(p, auth));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/departments/{id}/load")
    public DepartmentLoad departmentLoad(@PathVariable Long id, @RequestParam(required = false) Long semesterId,
                                         @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.departmentLoad(id, semesterId, p.getUser(), manager(p, auth));
    }

    @GetMapping("/departments/{id}/load.csv")
    public ResponseEntity<byte[]> departmentLoadCsv(@PathVariable Long id, @RequestParam(required = false) Long semesterId,
                                                    @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return file(load.departmentLoadCsv(id, semesterId, p.getUser(), manager(p, auth)), "teaching-load.csv", "text/csv");
    }

    @GetMapping("/departments/{id}/timetable")
    public TimetableResponse timetable(@PathVariable Long id, @RequestParam(required = false) Long semesterId,
                                       @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.timetable(id, semesterId, p.getUser(), manager(p, auth));
    }

    @PostMapping("/offerings/{id}/slots")
    public SlotResult addSlot(@PathVariable Long id, @Valid @RequestBody SlotInput in, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.addSlot(id, in, p.getUser(), manager(p, auth));
    }

    @DeleteMapping("/slots/{id}")
    public OfferingResponse removeSlot(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, Authentication auth) {
        return load.removeSlot(id, p.getUser(), manager(p, auth));
    }

    // ---- my teaching ----

    @GetMapping("/mine")
    public MyTeaching mine(@RequestParam(required = false) Long semesterId, @AuthenticationPrincipal UserPrincipal p) {
        return load.mine(p.getUser(), semesterId);
    }

    @GetMapping("/mine/timetable.ics")
    public ResponseEntity<byte[]> myCalendar(@RequestParam(required = false) Long semesterId, @AuthenticationPrincipal UserPrincipal p) {
        return file(load.myCalendar(p.getUser(), semesterId), "my-teaching-timetable.ics", "text/calendar");
    }

    /** The planning office acting in verified (step-up) mode. */
    private boolean manager(UserPrincipal p, Authentication auth) {
        return p.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("TEACHING_MANAGE")) && stepUp.verified(auth);
    }

    private static ResponseEntity<byte[]> file(String body, String name, String type) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(type + "; charset=utf-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(body.getBytes(StandardCharsets.UTF_8));
    }
}
