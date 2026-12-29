package com.uniservice.succession;

import com.uniservice.auth.entity.User;
import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.establishment.repository.EstablishmentPostRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.succession.dto.SuccessionDtos.*;
import com.uniservice.succession.entity.*;
import com.uniservice.succession.repository.*;
import com.uniservice.succession.service.SuccessionService;
import com.uniservice.training.entity.TrainingProgram;
import com.uniservice.training.repository.TrainingProgramRepository;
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
class SuccessionServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private KeyPostRepository keyPosts;
    @Mock private SuccessorRepository successors;
    @Mock private DevelopmentActionRepository actions;
    @Mock private TalentPoolRepository pools;
    @Mock private PoolMemberRepository poolMembers;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private EstablishmentPostRepository establishmentPosts;
    @Mock private TrainingProgramRepository trainingPrograms;

    private SuccessionService service;

    @BeforeEach
    void setUp() {
        service = new SuccessionService(keyPosts, successors, actions, pools, poolMembers, staffProfiles, orgUnits,
                establishmentPosts, trainingPrograms, new RetirementRule(new RetirementProperties()),
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        lenient().when(keyPosts.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(successors.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(actions.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---- risk ----

    @Test
    void anIncumbentRetiringWithinTwentyFourMonthsWithNoReadySuccessorIsHighRisk() {
        KeyPost k = post(staffRetiringOn(TODAY.plusMonths(18)));
        Retirement r = new Retirement(TODAY.plusMonths(18), "Age 65", 18);

        Risk risk = SuccessionService.risk(k, List.of(successor(k, Readiness.ONE_TO_TWO_YEARS)), r, TODAY);

        assertThat(risk.level()).isEqualTo("HIGH");
        assertThat(risk.flags()).containsExactly("RETIRING_SOON", "NO_READY_SUCCESSOR");
        assertThat(risk.readyNow()).isZero();
        assertThat(risk.successorCount()).isEqualTo(1);
    }

    @Test
    void aReadySuccessorBringsARetiringPostDownToMedium() {
        KeyPost k = post(staffRetiringOn(TODAY.plusMonths(6)));
        Retirement r = new Retirement(TODAY.plusMonths(6), "Age 65", 6);

        Risk risk = SuccessionService.risk(k, List.of(successor(k, Readiness.READY_NOW)), r, TODAY);

        assertThat(risk.level()).isEqualTo("MEDIUM");
        assertThat(risk.flags()).containsExactly("RETIRING_SOON");
        assertThat(risk.readyNow()).isEqualTo(1);
    }

    @Test
    void theWindowEndsExactlyTwentyFourMonthsAhead() {
        KeyPost k = post(staffRetiringOn(TODAY.plusMonths(24)));
        List<Successor> ready = List.of(successor(k, Readiness.READY_NOW));

        assertThat(SuccessionService.risk(k, ready, new Retirement(TODAY.plusMonths(24), "Age 65", 24), TODAY).flags())
                .containsExactly("RETIRING_SOON");
        assertThat(SuccessionService.risk(k, ready, new Retirement(TODAY.plusMonths(24).plusDays(1), "Age 65", 24), TODAY).flags())
                .isEmpty();
    }

    @Test
    void aVacantPostWithNoSuccessorIsHighRiskAndAWellCoveredPostIsLow() {
        KeyPost vacant = post(null);
        assertThat(SuccessionService.risk(vacant, List.of(), null, TODAY))
                .satisfies(r -> {
                    assertThat(r.level()).isEqualTo("HIGH");
                    assertThat(r.flags()).containsExactly("VACANT", "NO_SUCCESSOR");
                });

        KeyPost covered = post(staffRetiringOn(TODAY.plusYears(10)));
        Risk low = SuccessionService.risk(covered, List.of(successor(covered, Readiness.READY_NOW)),
                new Retirement(TODAY.plusYears(10), "Age 65", 120), TODAY);
        assertThat(low.level()).isEqualTo("LOW");
        assertThat(low.flags()).isEmpty();
    }

    @Test
    void aPostWhoseIncumbentHasLeftCountsAsVacant() {
        StaffProfile gone = staffRetiringOn(TODAY.plusYears(5));
        gone.setEmploymentStatus(EmploymentStatus.SEPARATED);
        KeyPost k = post(gone);

        assertThat(SuccessionService.risk(k, List.of(), null, TODAY).flags()).contains("VACANT");
    }

    @Test
    void theRiskListUsesTheRetirementRuleSkipsHealthyAndInactivePostsAndPutsTheWorstFirst() {
        // Born so that they reach 65 within a year: retiring soon, nobody ready.
        StaffProfile registrar = staffRetiringOn(TODAY.plusMonths(10));
        KeyPost soon = post(registrar);
        soon.setId(1L);
        soon.setTitle("Registrar");
        // Retires in 20 years with a ready successor: healthy.
        KeyPost healthy = post(staffRetiringOn(TODAY.plusYears(20)));
        healthy.setId(2L);
        healthy.setTitle("Bursar");
        // Long way off, but nobody named: medium.
        KeyPost noOne = post(staffRetiringOn(TODAY.plusYears(15)));
        noOne.setId(3L);
        noOne.setTitle("Dean of Science");
        KeyPost inactive = post(null);
        inactive.setId(4L);
        inactive.setActive(false);
        when(keyPosts.findAllByOrderByTitleAsc()).thenReturn(List.of(healthy, noOne, soon, inactive));
        when(successors.findByKeyPostOrderByIdAsc(soon)).thenReturn(List.of(successor(soon, Readiness.THREE_PLUS_YEARS)));
        when(successors.findByKeyPostOrderByIdAsc(healthy)).thenReturn(List.of(successor(healthy, Readiness.READY_NOW)));
        when(successors.findByKeyPostOrderByIdAsc(noOne)).thenReturn(List.of());

        List<RiskRow> rows = service.risks();

        assertThat(rows).extracting(RiskRow::title).containsExactly("Registrar", "Dean of Science");
        assertThat(rows.get(0).risk().level()).isEqualTo("HIGH");
        assertThat(rows.get(0).incumbentRetirement().date()).isEqualTo(TODAY.plusMonths(10));
        assertThat(rows.get(0).incumbentRetirement().monthsLeft()).isEqualTo(10);
        assertThat(rows.get(1).risk().flags()).containsExactly("NO_SUCCESSOR");
    }

    // ---- key posts and successors ----

    @Test
    void aKeyPostTakesItsUnitFromTheEstablishmentPostAndRejectsAMismatch() {
        OrgUnit science = unit(10L, "Faculty of Science");
        OrgUnit arts = unit(11L, "Faculty of Arts");
        EstablishmentPost dean = EstablishmentPost.builder().orgUnit(science).designation("Dean").build();
        dean.setId(5L);
        when(establishmentPosts.findById(5L)).thenReturn(Optional.of(dean));

        KeyPostResponse created = service.createKeyPost(new KeyPostInput("Dean, Science", null, 5L, null, Criticality.HIGH, true, " "));
        assertThat(created.orgUnitName()).isEqualTo("Faculty of Science");
        assertThat(created.establishmentLabel()).isEqualTo("Dean · Faculty of Science");
        assertThat(created.notes()).isNull();

        when(orgUnits.findById(11L)).thenReturn(Optional.of(arts));
        assertThatThrownBy(() -> service.createKeyPost(new KeyPostInput("Dean", 11L, 5L, null, Criticality.HIGH, true, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("belongs to Faculty of Science");
    }

    @Test
    void theIncumbentCannotAlsoBeASuccessorAndNobodyIsNominatedTwice() {
        StaffProfile incumbent = staffRetiringOn(TODAY.plusYears(3));
        incumbent.setId(100L);
        StaffProfile deputy = staffRetiringOn(TODAY.plusYears(20));
        deputy.setId(101L);
        KeyPost k = post(incumbent);
        k.setId(1L);
        when(keyPosts.findById(1L)).thenReturn(Optional.of(k));
        when(staffProfiles.findById(100L)).thenReturn(Optional.of(incumbent));
        when(staffProfiles.findById(101L)).thenReturn(Optional.of(deputy));

        assertThatThrownBy(() -> service.addSuccessor(1L, new SuccessorInput(100L, Readiness.READY_NOW, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already holds this post");

        when(successors.existsByKeyPostAndStaffProfile(k, deputy)).thenReturn(false);
        SuccessorResponse added = service.addSuccessor(1L, new SuccessorInput(101L, Readiness.ONE_TO_TWO_YEARS, "Acting HOD 2025"));
        assertThat(added.readiness()).isEqualTo(Readiness.ONE_TO_TWO_YEARS);
        assertThat(added.staff().id()).isEqualTo(101L);

        when(successors.existsByKeyPostAndStaffProfile(k, deputy)).thenReturn(true);
        assertThatThrownBy(() -> service.addSuccessor(1L, new SuccessorInput(101L, Readiness.READY_NOW, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already a nominated successor");

        // Making the nominated successor the incumbent must go through removing them first.
        assertThatThrownBy(() -> service.updateKeyPost(1L, new KeyPostInput("HOD", null, null, 101L, Criticality.MEDIUM, true, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("remove them from the successors first");
    }

    @Test
    void staffWhoHaveLeftCannotBeNominated() {
        StaffProfile gone = staffRetiringOn(TODAY.plusYears(3));
        gone.setEmploymentStatus(EmploymentStatus.SEPARATED);
        KeyPost k = post(null);
        when(keyPosts.findById(1L)).thenReturn(Optional.of(k));
        when(staffProfiles.findById(7L)).thenReturn(Optional.of(gone));

        assertThatThrownBy(() -> service.addSuccessor(1L, new SuccessorInput(7L, Readiness.READY_NOW, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("has left the university");
    }

    // ---- development actions ----

    @Test
    void aTrainingActionTakesItsDatesFromTheProgrammeAndOnlyTrainingCanLinkOne() {
        KeyPost k = post(null);
        Successor s = successor(k, Readiness.ONE_TO_TWO_YEARS);
        s.setId(9L);
        when(successors.findById(9L)).thenReturn(Optional.of(s));
        TrainingProgram leadership = TrainingProgram.builder().title("Leadership for HODs")
                .startDate(TODAY.plusMonths(1)).endDate(TODAY.plusMonths(2)).build();
        leadership.setId(3L);
        when(trainingPrograms.findById(3L)).thenReturn(Optional.of(leadership));

        ActionResponse a = service.addAction(9L, new ActionInput(ActionType.TRAINING, "Attend leadership course", 3L, null, null, ActionStatus.PLANNED));
        assertThat(a.trainingProgramTitle()).isEqualTo("Leadership for HODs");
        assertThat(a.startDate()).isEqualTo(TODAY.plusMonths(1));
        assertThat(a.dueDate()).isEqualTo(TODAY.plusMonths(2));
        assertThat(a.overdue()).isFalse();

        assertThatThrownBy(() -> service.addAction(9L, new ActionInput(ActionType.ACTING_APPOINTMENT, "Act as HOD", 3L, null, null, ActionStatus.PLANNED)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Only a training action");
        assertThatThrownBy(() -> service.addAction(9L, new ActionInput(ActionType.MENTORING, "Mentoring", null, TODAY, TODAY.minusDays(1), ActionStatus.PLANNED)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("due date cannot be before");
    }

    @Test
    void anOpenActionPastItsDueDateIsOverdueButADoneOneIsNot() {
        DevelopmentAction open = DevelopmentAction.builder().type(ActionType.ACTING_APPOINTMENT).description("Act as Bursar")
                .dueDate(TODAY.minusDays(1)).status(ActionStatus.IN_PROGRESS).build();
        DevelopmentAction done = DevelopmentAction.builder().type(ActionType.ACTING_APPOINTMENT).description("Act as Bursar")
                .dueDate(TODAY.minusDays(1)).status(ActionStatus.DONE).build();

        assertThat(SuccessionService.toResponse(open, TODAY).overdue()).isTrue();
        assertThat(SuccessionService.toResponse(done, TODAY).overdue()).isFalse();
    }

    @Test
    void removingASuccessorRemovesTheirActionsToo() {
        Successor s = successor(post(null), Readiness.READY_NOW);
        s.setId(4L);
        DevelopmentAction a = DevelopmentAction.builder().successor(s).type(ActionType.OTHER).description("x").build();
        when(successors.findById(4L)).thenReturn(Optional.of(s));
        when(actions.findBySuccessorOrderByIdAsc(s)).thenReturn(List.of(a));

        service.removeSuccessor(4L);

        verify(actions).deleteAll(List.of(a));
        verify(successors).delete(s);
    }

    // ---- helpers ----

    /** A non-professorial, permanent staff member who reaches 65 on {@code date} (first appointed recently). */
    private static StaffProfile staffRetiringOn(LocalDate date) {
        User u = User.builder().username("u" + date).firstName("Ada").lastName("Okafor").build();
        return StaffProfile.builder().user(u).staffNumber("UI/" + date).category(StaffCategory.NON_ACADEMIC)
                .designation("Registrar").employmentType(EmploymentType.FULL_TIME)
                .dateOfBirth(date.minusYears(65)).dateOfFirstAppointment(TODAY.minusYears(10)).build();
    }

    private static KeyPost post(StaffProfile incumbent) {
        return KeyPost.builder().title("Key post").incumbent(incumbent).criticality(Criticality.HIGH).build();
    }

    private static Successor successor(KeyPost k, Readiness readiness) {
        User u = User.builder().username("s").firstName("Bola").lastName("Ade").build();
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/S").build();
        return Successor.builder().keyPost(k).staffProfile(p).readiness(readiness).build();
    }

    private static OrgUnit unit(Long id, String name) {
        OrgUnit u = OrgUnit.builder().name(name).code(name).build();
        u.setId(id);
        return u;
    }
}
