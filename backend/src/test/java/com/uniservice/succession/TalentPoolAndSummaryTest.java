package com.uniservice.succession;

import com.uniservice.appraisal.entity.*;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.promotion.entity.PromotionApplication;
import com.uniservice.promotion.entity.PromotionApplicationStatus;
import com.uniservice.promotion.repository.PromotionApplicationRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.succession.dto.SuccessionDtos.*;
import com.uniservice.succession.entity.*;
import com.uniservice.succession.repository.PoolMemberRepository;
import com.uniservice.succession.repository.SuccessorRepository;
import com.uniservice.succession.repository.TalentPoolRepository;
import com.uniservice.succession.service.SuccessionService;
import com.uniservice.succession.service.SuccessorSummaryService;
import com.uniservice.succession.service.TalentPoolService;
import com.uniservice.training.entity.*;
import com.uniservice.training.repository.TrainingEnrollmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TalentPoolAndSummaryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final Clock CLOCK = Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    @Mock private TalentPoolRepository pools;
    @Mock private PoolMemberRepository members;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private AppraisalFormRepository appraisals;
    @Mock private TrainingEnrollmentRepository enrollments;
    @Mock private PromotionApplicationRepository promotions;
    @Mock private SuccessorRepository successors;
    @Mock private SuccessionService succession;

    private TalentPoolService poolService;
    private SuccessorSummaryService summaryService;

    @BeforeEach
    void setUp() {
        poolService = new TalentPoolService(pools, members, staffProfiles, CLOCK);
        summaryService = new SuccessorSummaryService(staffProfiles, appraisals, enrollments, promotions, successors, members, succession, CLOCK);
        lenient().when(pools.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(members.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void poolNamesAreUnique() {
        when(pools.existsByNameIgnoreCase("Future HODs")).thenReturn(true);
        assertThatThrownBy(() -> poolService.create(new PoolInput("  Future HODs ", null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already a talent pool");

        PoolResponse created = poolService.create(new PoolInput("Future Deans", "Senior lecturers and above"));
        assertThat(created.name()).isEqualTo("Future Deans");
    }

    @Test
    void aMemberIsAddedOnceDatedTodayAndLeaversAreRefused() {
        TalentPool pool = TalentPool.builder().name("Future HODs").build();
        pool.setId(1L);
        StaffProfile s = staff(5L);
        when(pools.findById(1L)).thenReturn(Optional.of(pool));
        when(staffProfiles.findById(5L)).thenReturn(Optional.of(s));

        poolService.addMember(1L, new MemberInput(5L, "Strong appraisal"));
        verify(members).save(argThat(m -> m.getAddedOn().equals(TODAY) && m.getNotes().equals("Strong appraisal") && m.getStaffProfile() == s));

        when(members.existsByPoolAndStaffProfile(pool, s)).thenReturn(true);
        assertThatThrownBy(() -> poolService.addMember(1L, new MemberInput(5L, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already in Future HODs");

        s.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThatThrownBy(() -> poolService.addMember(1L, new MemberInput(5L, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("has left");
    }

    @Test
    void theSummaryReadsAppraisalsTrainingPromotionsNominationsAndPools() {
        StaffProfile s = staff(5L);
        s.setLastPromotionDate(LocalDate.of(2023, 10, 1));
        when(staffProfiles.findById(5L)).thenReturn(Optional.of(s));
        AppraisalCycle cycle = new AppraisalCycle();
        cycle.setYear(2025);
        AppraisalForm form = AppraisalForm.builder().cycle(cycle).staffProfile(s).status(AppraisalStatus.COMPLETED)
                .overallGrading(OverallGrading.EXCELLENT).promotability(Promotability.WELL_FITTED).build();
        when(appraisals.findByStaffProfileOrderByCreatedAtDesc(s)).thenReturn(List.of(form));
        TrainingProgram program = TrainingProgram.builder().title("Leadership").trainingType(TrainingType.values()[0])
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 3, 5)).build();
        when(enrollments.findByStaffProfileOrderByCreatedAtDesc(s))
                .thenReturn(List.of(TrainingEnrollment.builder().program(program).staffProfile(s).status(EnrollmentStatus.ATTENDED).build()));
        when(promotions.findByStaffProfileOrderByCreatedAtDesc(s)).thenReturn(List.of(PromotionApplication.builder()
                .staffProfile(s).currentGradeLevel(12).requestedGradeLevel(13).eligibilityDate(LocalDate.of(2026, 10, 1))
                .status(PromotionApplicationStatus.RECOMMENDED).build()));
        KeyPost hod = KeyPost.builder().title("HOD, Chemistry").criticality(Criticality.MEDIUM).build();
        hod.setId(8L);
        when(successors.findByStaffProfileOrderByIdAsc(s)).thenReturn(List.of(
                Successor.builder().keyPost(hod).staffProfile(s).readiness(Readiness.READY_NOW).build()));
        TalentPool pool = TalentPool.builder().name("Future HODs").build();
        when(members.findByStaffProfileOrderByIdAsc(s)).thenReturn(List.of(PoolMember.builder().pool(pool).staffProfile(s).addedOn(TODAY).build()));

        StaffSummary summary = summaryService.summary(5L);

        assertThat(summary.staff().name()).isEqualTo("Chidi Eze");
        assertThat(summary.appraisals()).containsExactly(new AppraisalLine(2025, "COMPLETED", "EXCELLENT", "WELL_FITTED"));
        assertThat(summary.training()).extracting(TrainingLine::title, TrainingLine::status).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Leadership", "ATTENDED"));
        assertThat(summary.promotions()).containsExactly(new PromotionLine(12, 13, LocalDate.of(2026, 10, 1), "RECOMMENDED"));
        assertThat(summary.nominations()).containsExactly(new NominationLine(8L, "HOD, Chemistry", Readiness.READY_NOW));
        assertThat(summary.talentPools()).containsExactly("Future HODs");
        assertThat(summary.lastPromotionDate()).isEqualTo(LocalDate.of(2023, 10, 1));
    }

    private static StaffProfile staff(Long id) {
        User u = User.builder().username("ceze").firstName("Chidi").lastName("Eze").build();
        StaffProfile s = StaffProfile.builder().user(u).staffNumber("UI/" + id).designation("Senior Lecturer").build();
        s.setId(id);
        return s;
    }
}
