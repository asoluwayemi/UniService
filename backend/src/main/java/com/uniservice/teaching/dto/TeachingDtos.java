package com.uniservice.teaching.dto;

import com.uniservice.teaching.entity.SlotKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

public final class TeachingDtos {
    private TeachingDtos() {}

    // ---- sessions and semesters ----

    public record SessionInput(@NotBlank @Pattern(regexp = "\\d{4}/\\d{4}", message = "Write the session as e.g. 2026/2027") String name,
                               @NotNull LocalDate startDate, @NotNull LocalDate endDate) {}

    public record SemesterInput(@NotBlank @Size(max = 50) String name, @NotNull LocalDate startDate, @NotNull LocalDate endDate) {}

    public record SemesterResponse(Long id, Long sessionId, String sessionName, String name, String label,
                                   LocalDate startDate, LocalDate endDate, boolean current) {}

    public record SessionResponse(Long id, String name, LocalDate startDate, LocalDate endDate, List<SemesterResponse> semesters) {}

    // ---- catalogue ----

    public record CourseInput(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 200) String title,
                              @Min(0) @Max(30) int creditUnits, @Min(100) @Max(900) int level,
                              @Min(0) @Max(40) int lectureHours, @Min(0) @Max(40) int tutorialHours,
                              @Min(0) @Max(40) int practicalHours, @Min(0) @Max(10000) int expectedClassSize,
                              Boolean active) {}

    public record CourseResponse(Long id, Long departmentId, String departmentName, String code, String title, int creditUnits,
                                 int level, int lectureHours, int tutorialHours, int practicalHours, int weeklyHours,
                                 int expectedClassSize, boolean active) {}

    public record ImportError(int line, String message) {}

    /** What a catalogue upload did. When there are errors nothing is saved. */
    public record ImportResult(int created, int updated, List<ImportError> errors) {}

    // ---- norms ----

    public record NormResponse(String key, String label, int hours, int defaultHours) {}

    public record NormsInput(@NotNull Map<String, Integer> hours) {}

    // ---- scope ----

    public record DepartmentOption(Long id, String name, String facultyName) {}

    /** What the signed-in person may open: departments they head, faculties they lead, and whether they are a planner. */
    public record TeachingScope(List<DepartmentOption> departments, List<DepartmentOption> faculties, boolean planner) {}

    // ---- offerings ----

    public record LecturerShareInput(@NotNull Long staffProfileId, @Min(1) @Max(100) int sharePercent) {}

    public record AssignmentInput(@NotNull @Valid List<LecturerShareInput> lecturers, Long coordinatorId) {}

    public record OfferingInput(@NotNull Long courseId, @Valid List<LecturerShareInput> lecturers, Long coordinatorId) {}

    public record LecturerShare(Long staffProfileId, String name, int sharePercent, double hours) {}

    public record OfferingResponse(Long id, Long semesterId, CourseResponse course, List<LecturerShare> lecturers,
                                   Long coordinatorId, String coordinatorName, List<SlotResponse> slots, double scheduledHours) {}

    // ---- availability and load ----

    public record Absence(String kind, LocalDate startDate, LocalDate endDate) {}

    public record LecturerLoad(Long staffProfileId, String name, String staffNumber, String rank, String rankLabel,
                               boolean head, int norm, double hours, String status, List<String> courses,
                               boolean available, List<Absence> absences) {}

    public record DepartmentLoad(Long departmentId, String departmentName, String facultyName, SemesterResponse semester,
                                 List<LecturerLoad> lecturers, int offerings, int unassignedOfferings,
                                 double totalHours, int totalNorm, int overloaded, int underloaded) {}

    public record RollUpRow(Long departmentId, String departmentName, Long facultyId, String facultyName, int staff,
                            int unavailable, int offerings, int unassignedOfferings, double totalHours, int totalNorm,
                            int overloaded, int underloaded) {}

    public record RollUp(SemesterResponse semester, List<RollUpRow> rows) {}

    // ---- timetable ----

    public record SlotInput(@NotNull SlotKind kind, @NotNull DayOfWeek dayOfWeek, @NotNull LocalTime startTime,
                            @NotNull LocalTime endTime, @NotBlank @Size(max = 100) String venue) {}

    public record SlotResponse(Long id, Long offeringId, String courseCode, String courseTitle, SlotKind kind,
                               DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime, String venue, List<String> lecturers) {}

    /** Two slots that meet at the same time and share a lecturer (kind LECTURER) or a venue (kind VENUE). */
    public record Clash(String kind, String subject, SlotResponse first, SlotResponse second, String message) {}

    public record TimetableResponse(List<SlotResponse> slots, List<Clash> clashes) {}

    public record SlotResult(OfferingResponse offering, List<Clash> clashes) {}

    // ---- my teaching ----

    public record MyCourse(Long offeringId, String code, String title, String departmentName, int sharePercent, double hours,
                           boolean coordinator, String coordinatorName, List<String> coLecturers) {}

    public record MyTeaching(SemesterResponse semester, List<MyCourse> courses, double hours, int norm, String status,
                             String rankLabel, List<SlotResponse> timetable, List<Clash> clashes) {}
}
