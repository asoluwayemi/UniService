package com.uniservice.separation;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.auth.service.RefreshTokenService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.housing.entity.HousingAllocation;
import com.uniservice.housing.entity.HousingUnit;
import com.uniservice.housing.entity.UnitType;
import com.uniservice.housing.repository.HousingAllocationRepository;
import com.uniservice.property.entity.PropertyAssignment;
import com.uniservice.property.entity.PropertyItem;
import com.uniservice.property.repository.PropertyAssignmentRepository;
import com.uniservice.separation.dto.SeparationDtos.*;
import com.uniservice.separation.entity.*;
import com.uniservice.separation.repository.ExitClearanceTaskRepository;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.separation.service.SeparationApprovedEvent;
import com.uniservice.separation.service.SeparationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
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
class SeparationServiceTest {

    @Mock private SeparationRequestRepository requests;
    @Mock private ExitClearanceTaskRepository tasks;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private RefreshTokenService refreshTokens;
    @Mock private NotificationService notifications;
    @Mock private PropertyAssignmentRepository propertyAssignments;
    @Mock private HousingAllocationRepository housingAllocations;
    @Mock private com.uniservice.sabbatical.service.SabbaticalService sabbatical;
    @Mock private org.springframework.context.ApplicationEventPublisher events;

    private SeparationService service;
    private final LocalDate today = LocalDate.of(2027, 3, 1);
    private User staffUser;
    private User hr;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        service = new SeparationService(requests, tasks, staffProfiles, users, refreshTokens, notifications,
                Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC), propertyAssignments, housingAllocations, sabbatical, events);
        staffUser = new User();
        staffUser.setId(1L);
        staffUser.setUsername("staff");
        staffUser.setFirstName("Ada");
        staffUser.setLastName("Obi");
        staffUser.setEnabled(true);
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        profile = StaffProfile.builder().user(staffUser).staffNumber("S-1").employmentStatus(EmploymentStatus.ACTIVE).build();
        profile.setId(10L);
        lenient().when(requests.save(any(SeparationRequest.class))).thenAnswer(i -> {
            SeparationRequest r = i.getArgument(0);
            if (r.getId() == null) r.setId(50L);
            return r;
        });
        lenient().when(tasks.save(any(ExitClearanceTask.class))).thenAnswer(i -> i.getArgument(0));
    }

    private SeparationRequest request(SeparationStatus status) {
        SeparationRequest r = SeparationRequest.builder().staffProfile(profile).separationType(SeparationType.RESIGNATION)
                .lastWorkingDay(today.plusDays(30)).status(status).build();
        r.setId(50L);
        lenient().when(requests.findById(50L)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void staffCanResignAndHrIsNotified() {
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        SeparationResponse r = service.submitMine(
                new SubmitSeparationRequest(SeparationType.RESIGNATION, "Relocating", today.plusDays(30)), staffUser);

        assertThat(r.status()).isEqualTo(SeparationStatus.SUBMITTED);
        assertThat(r.initiatedByHr()).isFalse();
        verify(notifications).notify(eq(hr), contains("resignation"), eq("/offboarding"));
    }

    @Test
    void staffCannotSubmitTermination() {
        assertThatThrownBy(() -> service.submitMine(
                new SubmitSeparationRequest(SeparationType.TERMINATION, null, today.plusDays(1)), staffUser))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(requests);
    }

    @Test
    void staffCannotPickPastLastDayOrOpenASecondRequest() {
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        assertThatThrownBy(() -> service.submitMine(
                new SubmitSeparationRequest(SeparationType.RESIGNATION, null, today.minusDays(1)), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("past");

        when(requests.existsByStaffProfileAndStatusIn(eq(profile), anyCollection())).thenReturn(true);
        assertThatThrownBy(() -> service.submitMine(
                new SubmitSeparationRequest(SeparationType.RESIGNATION, null, today.plusDays(5)), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already an open");
    }

    @Test
    void approvalGeneratesClearanceChecklist() {
        request(SeparationStatus.SUBMITTED);

        SeparationResponse r = service.approve(50L, new ReviewRequest("ok"), hr);

        assertThat(r.status()).isEqualTo(SeparationStatus.APPROVED);
        verify(tasks, times(8)).save(any(ExitClearanceTask.class));
        verify(notifications).notify(eq(staffUser), contains("approved"), eq("/my-exit"));
        verify(events).publishEvent(new SeparationApprovedEvent(50L, SeparationType.RESIGNATION));
    }

    @Test
    void cannotApproveTwiceOrRejectAfterApproval() {
        request(SeparationStatus.APPROVED);
        assertThatThrownBy(() -> service.approve(50L, new ReviewRequest(null), hr)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.reject(50L, new ReviewRequest(null), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hrInitiatedSeparationIsApprovedImmediatelyEvenWithPastDate() {
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));

        SeparationResponse r = service.initiate(10L,
                new SubmitSeparationRequest(SeparationType.TERMINATION, "Misconduct", today.minusDays(2)), hr);

        assertThat(r.status()).isEqualTo(SeparationStatus.APPROVED);
        assertThat(r.initiatedByHr()).isTrue();
        verify(tasks, times(8)).save(any(ExitClearanceTask.class));
    }

    @Test
    void onlyOwnerCanWithdrawAndOnlyBeforeReview() {
        SeparationRequest r = request(SeparationStatus.SUBMITTED);
        assertThatThrownBy(() -> service.withdraw(50L, hr)).isInstanceOf(AccessDeniedException.class);

        assertThat(service.withdraw(50L, staffUser).status()).isEqualTo(SeparationStatus.WITHDRAWN);

        r.setStatus(SeparationStatus.APPROVED);
        assertThatThrownBy(() -> service.withdraw(50L, staffUser)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void completionBlockedWhileClearancePending() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        when(tasks.countBySeparationRequestAndStatus(r, ClearanceStatus.PENDING)).thenReturn(2L);

        assertThatThrownBy(() -> service.complete(50L, new CompleteSeparationRequest(null, null, null, true), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2 clearance");
        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
    }

    @Test
    void completionSeparatesStaffDisablesLoginAndRevokesTokens() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        when(tasks.countBySeparationRequestAndStatus(r, ClearanceStatus.PENDING)).thenReturn(0L);

        SeparationResponse res = service.complete(50L,
                new CompleteSeparationRequest(new BigDecimal("250000.00"), "Gratuity", "Positive", true), hr);

        assertThat(res.status()).isEqualTo(SeparationStatus.COMPLETED);
        assertThat(res.settlementAmount()).isEqualByComparingTo("250000.00");
        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.SEPARATED);
        assertThat(staffUser.isEnabled()).isFalse();
        verify(refreshTokens).revokeAll(staffUser);
    }

    @Test
    void completionCanKeepLoginEnabled() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        when(tasks.countBySeparationRequestAndStatus(r, ClearanceStatus.PENDING)).thenReturn(0L);

        service.complete(50L, new CompleteSeparationRequest(null, null, null, false), hr);

        assertThat(staffUser.isEnabled()).isTrue();
        verifyNoInteractions(refreshTokens);
        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.SEPARATED);
    }

    @Test
    void clearanceFrozenOutsideApprovedState() {
        SeparationRequest r = request(SeparationStatus.COMPLETED);
        ExitClearanceTask t = ExitClearanceTask.builder().separationRequest(r).title("x").department("HR").build();
        when(tasks.findById(9L)).thenReturn(Optional.of(t));

        assertThatThrownBy(() -> service.clear(9L, new ClearanceUpdateRequest(null), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void alreadySeparatedStaffCannotStartAnotherExit() {
        profile.setEmploymentStatus(EmploymentStatus.SEPARATED);
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));

        assertThatThrownBy(() -> service.initiate(10L,
                new SubmitSeparationRequest(SeparationType.CONTRACT_END, null, today), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already separated");
    }

    private ExitClearanceTask propertyTask(SeparationRequest r) {
        ExitClearanceTask t = ExitClearanceTask.builder().separationRequest(r).department("Facilities")
                .title("Return of university property and equipment").build();
        t.setId(9L);
        when(tasks.findById(9L)).thenReturn(Optional.of(t));
        return t;
    }

    private PropertyAssignment held(String name, String tag) {
        PropertyItem item = PropertyItem.builder().name(name).tagNumber(tag).build();
        return PropertyAssignment.builder().item(item).staffProfile(profile).issuedOn(today.minusDays(100)).build();
    }

    @Test
    void propertyClearanceListsItemsStillHeldAndCannotBeClearedUntilReturned() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        ExitClearanceTask t = propertyTask(r);
        ExitClearanceTask other = ExitClearanceTask.builder().separationRequest(r).department("HR").title("Exit interview").build();
        when(tasks.findBySeparationRequestOrderByIdAsc(r)).thenReturn(List.of(t, other));
        when(propertyAssignments.findByStaffProfileAndReturnedOnIsNullOrderByIssuedOnAscIdAsc(profile))
                .thenReturn(List.of(held("Dell laptop", "LT-1"), held("Office key", "KY-7")));

        List<ClearanceTaskResponse> items = service.clearance(50L);
        assertThat(items.get(0).outstandingProperty()).containsExactly("Dell laptop (tag LT-1)", "Office key (tag KY-7)");
        assertThat(items.get(1).outstandingProperty()).isEmpty();

        assertThatThrownBy(() -> service.clear(9L, new ClearanceUpdateRequest(null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2 item(s)").hasMessageContaining("LT-1");
        assertThat(t.getStatus()).isEqualTo(ClearanceStatus.PENDING);
        verify(tasks, never()).save(t);
    }

    @Test
    void propertyClearanceCanBeClearedOnceEverythingIsReturned() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        ExitClearanceTask t = propertyTask(r);
        when(propertyAssignments.findByStaffProfileAndReturnedOnIsNullOrderByIssuedOnAscIdAsc(profile)).thenReturn(List.of());

        ClearanceTaskResponse res = service.clear(9L, new ClearanceUpdateRequest("All returned"), hr);

        assertThat(res.status()).isEqualTo(ClearanceStatus.CLEARED);
        assertThat(res.outstandingProperty()).isEmpty();
    }

    @Test
    void otherClearanceItemsDoNotLookAtProperty() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        ExitClearanceTask t = ExitClearanceTask.builder().separationRequest(r).department("HR").title("Exit interview").build();
        when(tasks.findById(9L)).thenReturn(Optional.of(t));

        assertThat(service.clear(9L, new ClearanceUpdateRequest(null), hr).status()).isEqualTo(ClearanceStatus.CLEARED);
        verifyNoInteractions(propertyAssignments);
    }

    private ExitClearanceTask housingTask(SeparationRequest r) {
        ExitClearanceTask t = ExitClearanceTask.builder().separationRequest(r).department("Estates")
                .title("Return of university quarters").build();
        t.setId(9L);
        when(tasks.findById(9L)).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void housingClearanceShowsQuartersStillOccupiedAndCannotBeClearedUntilVacated() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        ExitClearanceTask t = housingTask(r);
        when(tasks.findBySeparationRequestOrderByIdAsc(r)).thenReturn(List.of(t));
        HousingUnit unit = HousingUnit.builder().estate("Staff Quarters").block("A").unitNumber("3")
                .unitType(UnitType.TWO_BEDROOM_FLAT).monthlyRent(new BigDecimal("15000")).build();
        HousingAllocation a = HousingAllocation.builder().unit(unit).staffProfile(profile).occupiedOn(LocalDate.of(2024, 5, 1)).build();
        when(housingAllocations.findFirstByStaffProfileAndVacatedOnIsNull(profile)).thenReturn(Optional.of(a));

        assertThat(service.clearance(50L).get(0).outstandingProperty())
                .containsExactly("Unit 3, Block A, Staff Quarters (occupied since 2024-05-01)");
        assertThatThrownBy(() -> service.clear(9L, new ClearanceUpdateRequest(null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("still occupies Unit 3, Block A");
        assertThat(t.getStatus()).isEqualTo(ClearanceStatus.PENDING);
        verifyNoInteractions(propertyAssignments);
    }

    @Test
    void housingClearanceCanBeClearedOnceTheQuartersAreVacated() {
        SeparationRequest r = request(SeparationStatus.APPROVED);
        housingTask(r);
        when(housingAllocations.findFirstByStaffProfileAndVacatedOnIsNull(profile)).thenReturn(Optional.empty());

        ClearanceTaskResponse res = service.clear(9L, new ClearanceUpdateRequest("Keys returned"), hr);

        assertThat(res.status()).isEqualTo(ClearanceStatus.CLEARED);
        assertThat(res.outstandingProperty()).isEmpty();
    }

    @Test
    void approvalAddsTheQuartersClearanceItem() {
        request(SeparationStatus.SUBMITTED);
        service.approve(50L, new ReviewRequest(null), hr);
        var saved = org.mockito.ArgumentCaptor.forClass(ExitClearanceTask.class);
        verify(tasks, atLeastOnce()).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(ExitClearanceTask::getTitle).contains("Return of university quarters");
    }

    @Test
    void leaverWhoOwesStudyBondIsFlaggedOnClearance() {
        request(SeparationStatus.SUBMITTED);
        when(sabbatical.bondOwedNote(profile)).thenReturn(Optional.of("Owes bond: 20 month(s) of service"));

        service.approve(50L, new ReviewRequest("ok"), hr);

        verify(tasks, times(9)).save(any(ExitClearanceTask.class));
        verify(tasks).save(argThat(t -> t.getTitle().startsWith("Owes bond") && "HR".equals(t.getDepartment())
                && t.getNotes().contains("20 month")));
    }

    @Test
    void leaverWithNoBondGetsNoBondItem() {
        request(SeparationStatus.SUBMITTED);
        when(sabbatical.bondOwedNote(profile)).thenReturn(Optional.empty());

        service.approve(50L, new ReviewRequest("ok"), hr);

        verify(tasks, never()).save(argThat(t -> t.getTitle().startsWith("Owes bond")));
    }
}
