package com.uniservice.training;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.training.dto.TrainingDtos.*;
import com.uniservice.training.entity.*;
import com.uniservice.training.repository.TrainingEnrollmentRepository;
import com.uniservice.training.repository.TrainingProgramRepository;
import com.uniservice.training.service.TrainingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TrainingServiceTest {

    @Mock private TrainingProgramRepository programs;
    @Mock private TrainingEnrollmentRepository enrollments;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;

    private TrainingService service;
    private final LocalDate today = LocalDate.of(2027, 3, 1);
    private User staffUser;
    private User hr;
    private StaffProfile profile;
    private TrainingProgram program;

    @BeforeEach
    void setUp() {
        service = new TrainingService(programs, enrollments, staffProfiles, users, notifications,
                Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        staffUser = new User();
        staffUser.setId(1L);
        staffUser.setUsername("staff");
        staffUser.setFirstName("Ada");
        staffUser.setLastName("Obi");
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        profile = StaffProfile.builder().user(staffUser).staffNumber("S-1").employmentStatus(EmploymentStatus.ACTIVE).build();
        profile.setId(10L);
        program = TrainingProgram.builder().title("Research Methods").trainingType(TrainingType.WORKSHOP)
                .startDate(today.plusDays(10)).endDate(today.plusDays(12)).durationHours(18).capacity(2).build();
        program.setId(5L);
        lenient().when(programs.findById(5L)).thenReturn(Optional.of(program));
        lenient().when(programs.save(any(TrainingProgram.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(enrollments.save(any(TrainingEnrollment.class))).thenAnswer(i -> {
            TrainingEnrollment e = i.getArgument(0);
            if (e.getId() == null) e.setId(70L);
            return e;
        });
    }

    private TrainingEnrollment enrollment(EnrollmentStatus status) {
        TrainingEnrollment e = TrainingEnrollment.builder().program(program).staffProfile(profile).status(status).build();
        e.setId(70L);
        lenient().when(enrollments.findById(70L)).thenReturn(Optional.of(e));
        return e;
    }

    private ProgramRequest programRequest(LocalDate start, LocalDate end, Integer capacity) {
        return new ProgramRequest("Research Methods", TrainingType.WORKSHOP, "Graduate School", null, "Senate Hall",
                start, end, 18, capacity, null);
    }

    @Test
    void request_createsPendingRequestAndNotifiesHr() {
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        EnrollmentResponse r = service.request(5L, new EnrollmentRequest("Needed for my PhD supervision"), staffUser);

        assertThat(r.status()).isEqualTo(EnrollmentStatus.REQUESTED);
        assertThat(r.nominatedByHr()).isFalse();
        assertThat(r.justification()).isEqualTo("Needed for my PhD supervision");
        verify(notifications).notify(eq(hr), contains("Research Methods"), eq("/training"));
    }

    @Test
    void request_refused_whenProgrammeAlreadyStarted() {
        program.setStartDate(today);
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.request(5L, new EnrollmentRequest(null), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already started");
    }

    @Test
    void request_refused_whenAlreadyEnrolled() {
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(enrollments.existsByProgramAndStaffProfileAndStatusIn(program, profile, EnrollmentStatus.ACTIVE)).thenReturn(true);

        assertThatThrownBy(() -> service.request(5L, new EnrollmentRequest(null), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already has a place");
        verify(enrollments, never()).save(any());
    }

    @Test
    void request_refused_forSeparatedStaff() {
        profile.setEmploymentStatus(EmploymentStatus.SEPARATED);
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.request(5L, new EnrollmentRequest(null), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("separated");
    }

    @Test
    void request_refused_whenProgrammeCancelled() {
        program.setStatus(ProgramStatus.CANCELLED);
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.request(5L, new EnrollmentRequest(null), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cancelled");
    }

    @Test
    void approve_marksApprovedAndNotifiesStaff() {
        enrollment(EnrollmentStatus.REQUESTED);
        when(enrollments.countByProgramAndStatusIn(program, EnrollmentStatus.SEATED)).thenReturn(1L);

        EnrollmentResponse r = service.approve(70L, new ReviewRequest("Approved"), hr);

        assertThat(r.status()).isEqualTo(EnrollmentStatus.APPROVED);
        assertThat(r.reviewedBy()).isEqualTo("hr");
        verify(notifications).notify(eq(staffUser), contains("approved"), eq("/my-training"));
    }

    @Test
    void approve_refused_whenProgrammeFull() {
        enrollment(EnrollmentStatus.REQUESTED);
        when(enrollments.countByProgramAndStatusIn(program, EnrollmentStatus.SEATED)).thenReturn(2L);

        assertThatThrownBy(() -> service.approve(70L, new ReviewRequest(null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("full");
    }

    @Test
    void reject_onlyForPendingRequests() {
        enrollment(EnrollmentStatus.APPROVED);

        assertThatThrownBy(() -> service.reject(70L, new ReviewRequest(null), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nominate_approvesPlacesImmediately() {
        StaffProfile other = StaffProfile.builder().user(hr).staffNumber("S-2").employmentStatus(EmploymentStatus.ACTIVE).build();
        other.setId(11L);
        hr.setFirstName("Bola");
        hr.setLastName("Ade");
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));
        when(staffProfiles.findById(11L)).thenReturn(Optional.of(other));

        List<EnrollmentResponse> r = service.nominate(5L, new NominateRequest(List.of(10L, 11L, 10L)), hr);

        assertThat(r).hasSize(2);
        assertThat(r).allSatisfy(e -> {
            assertThat(e.status()).isEqualTo(EnrollmentStatus.APPROVED);
            assertThat(e.nominatedByHr()).isTrue();
        });
        verify(notifications, times(2)).notify(any(), contains("nominated"), eq("/my-training"));
    }

    @Test
    void nominate_refused_whenNotEnoughPlaces() {
        when(enrollments.countByProgramAndStatusIn(program, EnrollmentStatus.SEATED)).thenReturn(1L);

        assertThatThrownBy(() -> service.nominate(5L, new NominateRequest(List.of(10L, 11L)), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Only 1 place");
        verify(enrollments, never()).save(any());
    }

    @Test
    void withdraw_onlyByOwner() {
        enrollment(EnrollmentStatus.REQUESTED);

        assertThatThrownBy(() -> service.withdraw(70L, hr)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void withdraw_setsWithdrawn_beforeStart() {
        enrollment(EnrollmentStatus.APPROVED);

        assertThat(service.withdraw(70L, staffUser).status()).isEqualTo(EnrollmentStatus.WITHDRAWN);
    }

    @Test
    void recordAttendance_refused_beforeStart() {
        enrollment(EnrollmentStatus.APPROVED);

        assertThatThrownBy(() -> service.recordAttendance(70L, new AttendanceRequest(true, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not started");
    }

    @Test
    void recordAttendance_marksAttendedWithCertificate_orNoShow() {
        program.setStartDate(today.minusDays(2));
        TrainingEnrollment e = enrollment(EnrollmentStatus.APPROVED);

        EnrollmentResponse attended = service.recordAttendance(70L, new AttendanceRequest(true, "CERT-9"), hr);
        assertThat(attended.status()).isEqualTo(EnrollmentStatus.ATTENDED);
        assertThat(attended.certificateNumber()).isEqualTo("CERT-9");

        EnrollmentResponse corrected = service.recordAttendance(70L, new AttendanceRequest(false, "CERT-9"), hr);
        assertThat(corrected.status()).isEqualTo(EnrollmentStatus.NO_SHOW);
        assertThat(e.getCertificateNumber()).isNull();
    }

    @Test
    void recordAttendance_refused_forPendingRequest() {
        program.setStartDate(today.minusDays(2));
        enrollment(EnrollmentStatus.REQUESTED);

        assertThatThrownBy(() -> service.recordAttendance(70L, new AttendanceRequest(true, null), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void feedback_onlyAfterAttending() {
        enrollment(EnrollmentStatus.APPROVED);

        assertThatThrownBy(() -> service.feedback(70L, new FeedbackRequest(5, "Great"), staffUser))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void feedback_savesRating() {
        enrollment(EnrollmentStatus.ATTENDED);

        EnrollmentResponse r = service.feedback(70L, new FeedbackRequest(4, "Useful"), staffUser);

        assertThat(r.rating()).isEqualTo(4);
        assertThat(r.feedback()).isEqualTo("Useful");
    }

    @Test
    void createProgram_rejectsEndBeforeStart() {
        assertThatThrownBy(() -> service.createProgram(programRequest(today.plusDays(5), today.plusDays(4), null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("end date");
    }

    @Test
    void updateProgram_refusesCapacityBelowApprovedPlaces() {
        when(enrollments.countByProgramAndStatusIn(program, EnrollmentStatus.SEATED)).thenReturn(3L);

        assertThatThrownBy(() -> service.updateProgram(5L, programRequest(today.plusDays(10), today.plusDays(12), 2), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Capacity");
    }

    @Test
    void cancelProgram_cancelsOpenPlacesAndNotifies() {
        TrainingEnrollment pending = enrollment(EnrollmentStatus.REQUESTED);
        when(enrollments.findByProgramAndStatusIn(eq(program), anyCollection())).thenReturn(List.of(pending));

        ProgramResponse r = service.cancelProgram(5L, new ReviewRequest("Facilitator unavailable"), hr);

        assertThat(r.status()).isEqualTo(ProgramStatus.CANCELLED);
        assertThat(pending.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
        verify(notifications).notify(eq(staffUser), contains("Facilitator unavailable"), eq("/my-training"));
    }

    @Test
    void completeProgram_refused_beforeEnd() {
        assertThatThrownBy(() -> service.completeProgram(5L, hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not ended");
    }

    @Test
    void completeProgram_refused_whileAttendanceUnrecorded() {
        program.setStartDate(today.minusDays(3));
        program.setEndDate(today.minusDays(1));
        when(enrollments.countByProgramAndStatus(program, EnrollmentStatus.REQUESTED)).thenReturn(0L);
        when(enrollments.countByProgramAndStatus(program, EnrollmentStatus.APPROVED)).thenReturn(2L);

        assertThatThrownBy(() -> service.completeProgram(5L, hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2 participant(s)");
    }

    @Test
    void completeProgram_closesOnceEverythingIsRecorded() {
        program.setStartDate(today.minusDays(3));
        program.setEndDate(today.minusDays(1));

        assertThat(service.completeProgram(5L, hr).status()).isEqualTo(ProgramStatus.COMPLETED);
    }

    @Test
    void history_countsOnlyAttendedTrainingAndTotalsHours() {
        TrainingProgram second = TrainingProgram.builder().title("Teaching Skills").trainingType(TrainingType.COURSE)
                .startDate(today.minusDays(40)).endDate(today.minusDays(38)).durationHours(12).build();
        second.setId(6L);
        TrainingEnrollment a = TrainingEnrollment.builder().program(program).staffProfile(profile).status(EnrollmentStatus.ATTENDED).build();
        TrainingEnrollment b = TrainingEnrollment.builder().program(second).staffProfile(profile).status(EnrollmentStatus.ATTENDED).build();
        TrainingEnrollment c = TrainingEnrollment.builder().program(second).staffProfile(profile).status(EnrollmentStatus.NO_SHOW).build();
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));
        when(enrollments.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(a, b, c));

        TrainingHistoryResponse h = service.history(10L);

        assertThat(h.programsAttended()).isEqualTo(2);
        assertThat(h.totalHours()).isEqualTo(30);
    }

    @Test
    void programResponse_reportsSeatsPendingAndAverageRating() {
        TrainingEnrollment a = TrainingEnrollment.builder().program(program).staffProfile(profile).status(EnrollmentStatus.ATTENDED).rating(4).build();
        TrainingEnrollment b = TrainingEnrollment.builder().program(program).staffProfile(profile).status(EnrollmentStatus.ATTENDED).rating(5).build();
        TrainingEnrollment c = TrainingEnrollment.builder().program(program).staffProfile(profile).status(EnrollmentStatus.REQUESTED).build();
        when(programs.findAllByOrderByStartDateDesc()).thenReturn(List.of(program));
        when(enrollments.findByProgramOrderByCreatedAtAsc(program)).thenReturn(List.of(a, b, c));

        ProgramResponse r = service.listPrograms(null).get(0);

        assertThat(r.seatsTaken()).isEqualTo(2);
        assertThat(r.pendingRequests()).isEqualTo(1);
        assertThat(r.attended()).isEqualTo(2);
        assertThat(r.averageRating()).isEqualTo(4.5);
    }
}
