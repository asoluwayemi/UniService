package com.uniservice.travel;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.travel.dto.TravelDtos.*;
import com.uniservice.travel.entity.*;
import com.uniservice.travel.repository.TravelRequestRepository;
import com.uniservice.travel.service.TravelService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TravelServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private TravelRequestRepository requests;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private LeaveRequestRepository leaves;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private UserRepository users;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;

    private TravelService service;
    private User adaUser;
    private User head;
    private User hr;
    private StaffProfile ada;

    @BeforeEach
    void setUp() {
        service = new TravelService(requests, staffProfiles, leaves, orgUnits, users, storage, notifications,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "Ada", "Obi");
        head = user(6L, "Bayo", "Ade");
        hr = user(9L, "Hauwa", "Bello");
        OrgUnit faculty = OrgUnit.builder().name("Faculty of Science").head(user(1L, "Dean", "One")).build();
        faculty.setId(100L);
        OrgUnit dept = OrgUnit.builder().name("Physics").head(head).parent(faculty).build();
        dept.setId(101L);
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").orgUnit(dept).build();
        ada.setId(10L);
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(requests.save(any())).thenAnswer(inv -> {
            TravelRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(40L);
            return r;
        });
        lenient().when(leaves.findByStaffProfileAndStatusIn(any(), any())).thenReturn(List.of());
    }

    // ---- sending a request ----

    @Test
    void newRequestGoesToTheHeadOfUnitWithTheCostAddedUp() {
        TravelResponse r = service.create(adaUser, input(TODAY.plusDays(10), TODAY.plusDays(14)), null);

        assertThat(r.status()).isEqualTo(TravelStatus.PENDING_HEAD);
        assertThat(r.estimatedCost()).isEqualByComparingTo("350000.00");
        assertThat(r.headApproverName()).isEqualTo("Bayo Ade");
        assertThat(r.days()).isEqualTo(5);
        verify(notifications).notify(eq(head), contains("Ada Obi has asked to travel"), eq("/travel/approvals"));
    }

    @Test
    void theHeadIsTheNextUnitUpWhenTheTravellerHeadsTheirOwnUnit() {
        ada.getOrgUnit().setHead(adaUser);

        TravelResponse r = service.create(adaUser, input(TODAY.plusDays(10), TODAY.plusDays(14)), null);

        assertThat(r.headApproverName()).isEqualTo("Dean One");
    }

    @Test
    void withNoHeadOnRecordTheRequestGoesStraightToHr() {
        ada.setOrgUnit(null);
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
        when(users.findByRoles_NameAndEnabledTrue("FINANCE_OFFICER")).thenReturn(List.of(hr));

        TravelResponse r = service.create(adaUser, input(TODAY.plusDays(10), TODAY.plusDays(14)), null);

        assertThat(r.status()).isEqualTo(TravelStatus.PENDING_HR);
        verify(notifications, times(1)).notify(eq(hr), anyString(), eq("/travel/manage"));
    }

    @Test
    void supportingDocumentIsKeptInDocumentStorage() {
        MockMultipartFile file = new MockMultipartFile("file", "invite.pdf", "application/pdf", new byte[]{1});
        when(storage.store(file, adaUser)).thenReturn(StoredDocument.builder().originalFilename("invite.pdf").sizeBytes(1).build());

        TravelResponse r = service.create(adaUser, input(TODAY.plusDays(10), TODAY.plusDays(14)), file);

        assertThat(r.supportingDocument().fileName()).isEqualTo("invite.pdf");
    }

    @Test
    void datesMustMakeSense() {
        assertThatThrownBy(() -> service.create(adaUser, input(TODAY.plusDays(10), TODAY.plusDays(9)), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("return date");
        assertThatThrownBy(() -> service.create(adaUser, input(TODAY.minusDays(1), TODAY.plusDays(2)), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("past");
    }

    @Test
    void travelOverlappingApprovedLeaveIsFlagged() {
        LeaveRequest leave = LeaveRequest.builder().staffProfile(ada).leaveType(LeaveType.values()[0])
                .startDate(TODAY.plusDays(13)).endDate(TODAY.plusDays(20)).status(LeaveStatus.APPROVED).build();
        leave.setId(77L);
        when(leaves.findByStaffProfileAndStatusIn(ada, List.of(LeaveStatus.APPROVED))).thenReturn(List.of(leave));

        TravelResponse r = service.create(adaUser, input(TODAY.plusDays(10), TODAY.plusDays(14)), null);
        assertThat(r.leaveOverlaps()).extracting(LeaveOverlap::leaveId).containsExactly(77L);

        TravelResponse clear = service.create(adaUser, input(TODAY.plusDays(2), TODAY.plusDays(5)), null);
        assertThat(clear.leaveOverlaps()).isEmpty();
    }

    // ---- approval order and who may approve ----

    @Test
    void headApprovesFirstThenHrGivesTheFinalAmount() {
        TravelRequest r = pending(TravelStatus.PENDING_HEAD);
        when(users.findByRoles_NameAndEnabledTrue(anyString())).thenReturn(List.of(hr));

        TravelResponse afterHead = service.headDecide(r.getId(), new Decision(true, new BigDecimal("300000"), null), head);
        assertThat(afterHead.status()).isEqualTo(TravelStatus.PENDING_HR);
        assertThat(afterHead.headAmount()).isEqualByComparingTo("300000");

        TravelResponse done = service.finalDecide(r.getId(), new Decision(true, null, "Fine"), hr);
        assertThat(done.status()).isEqualTo(TravelStatus.APPROVED);
        assertThat(done.approvedAmount()).isEqualByComparingTo("300000"); // defaults to the head's amount
        assertThat(done.finalDecidedBy()).isEqualTo("Hauwa Bello");
        verify(notifications).notify(eq(adaUser), contains("approved for ₦300,000.00"), eq("/my-travel"));
    }

    @Test
    void hrCannotDecideBeforeTheHead() {
        TravelRequest r = pending(TravelStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.finalDecide(r.getId(), new Decision(true, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("head of unit has not reviewed");
        assertThat(r.getStatus()).isEqualTo(TravelStatus.PENDING_HEAD);
    }

    @Test
    void onlyTheTravellersHeadMayReviewAtTheFirstStep() {
        TravelRequest r = pending(TravelStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(true, null, null), hr))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(true, null, null), adaUser))
                .isInstanceOf(AccessDeniedException.class).hasMessageContaining("your own");
    }

    @Test
    void nobodyDecidesTheirOwnRequestAtTheFinalStep() {
        TravelRequest r = pending(TravelStatus.PENDING_HR);

        assertThatThrownBy(() -> service.finalDecide(r.getId(), new Decision(true, null, null), adaUser))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void approvedAmountCannotExceedWhatWasAskedFor() {
        TravelRequest r = pending(TravelStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(true, new BigDecimal("400000"), null), head))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cannot be more");
    }

    @Test
    void rejectingNeedsAReasonAndEndsTheRequest() {
        TravelRequest r = pending(TravelStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(false, null, " "), head))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reason");

        TravelResponse out = service.headDecide(r.getId(), new Decision(false, null, "Budget exhausted"), head);
        assertThat(out.status()).isEqualTo(TravelStatus.REJECTED);
        assertThat(out.headComment()).isEqualTo("Budget exhausted");
        assertThatThrownBy(() -> service.finalDecide(r.getId(), new Decision(true, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already");
    }

    // ---- withdrawing ----

    @Test
    void travellerCanWithdrawWhileItIsWithEitherApprover() {
        TravelRequest withHead = pending(TravelStatus.PENDING_HEAD);
        assertThat(service.withdraw(withHead.getId(), adaUser).status()).isEqualTo(TravelStatus.WITHDRAWN);

        TravelRequest withHr = pending(TravelStatus.PENDING_HR);
        withHr.setId(41L);
        when(requests.findById(41L)).thenReturn(Optional.of(withHr));
        assertThat(service.withdraw(41L, adaUser).status()).isEqualTo(TravelStatus.WITHDRAWN);
    }

    @Test
    void cannotWithdrawAfterADecisionOrSomeoneElsesRequest() {
        TravelRequest r = pending(TravelStatus.APPROVED);
        assertThatThrownBy(() -> service.withdraw(r.getId(), adaUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already");

        r.setStatus(TravelStatus.PENDING_HEAD);
        assertThatThrownBy(() -> service.withdraw(r.getId(), head)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- trip reports ----

    @Test
    void reportCanBeFiledOnceBackAndOnlyOnce() {
        TravelRequest r = approvedTrip(TODAY.plusDays(1));
        assertThatThrownBy(() -> service.submitReport(r.getId(), adaUser, "Went well", BigDecimal.TEN, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("once you are back");

        r.setReturnDate(TODAY.minusDays(3));
        r.setDepartureDate(TODAY.minusDays(6));
        TravelResponse out = service.submitReport(r.getId(), adaUser, "Presented the paper", new BigDecimal("280000"), null);
        assertThat(out.reportSubmittedAt()).isNotNull();
        assertThat(out.reportActualCost()).isEqualByComparingTo("280000");

        assertThatThrownBy(() -> service.submitReport(r.getId(), adaUser, "Again", BigDecimal.ONE, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already filed");
    }

    @Test
    void reportIsOverdueFourteenDaysAfterReturning() {
        TravelRequest onTime = approvedTrip(TODAY.minusDays(14));
        TravelResponse r = service.get(onTime.getId(), adaUser, false);
        assertThat(r.reportDueDate()).isEqualTo(TODAY);
        assertThat(r.reportOverdue()).isFalse();

        onTime.setReturnDate(TODAY.minusDays(15));
        assertThat(service.get(onTime.getId(), adaUser, false).reportOverdue()).isTrue();
    }

    @Test
    void overdueReportsAreListedForHrAndTheTravellerSeesTheReportDue() {
        TravelRequest late = approvedTrip(TODAY.minusDays(20));
        when(requests.findByStatusAndReportSubmittedAtIsNullAndReturnDateBeforeOrderByReturnDateAsc(TravelStatus.APPROVED, TODAY.minusDays(14)))
                .thenReturn(List.of(late));
        when(requests.findByStaffProfileOrderByDepartureDateDescIdDesc(ada)).thenReturn(List.of(late));

        assertThat(service.overdueReports()).extracting(TravelResponse::id).containsExactly(late.getId());

        List<PendingAction> mine = service.pendingActions(adaUser, Set.of());
        assertThat(mine).singleElement().satisfies(a -> {
            assertThat(a.title()).isEqualTo("File your trip report: Lagos");
            assertThat(a.overdue()).isTrue();
            assertThat(a.dueDate()).isEqualTo(TODAY.minusDays(6));
        });

        when(staffProfiles.findByUser(hr)).thenReturn(Optional.empty());
        when(requests.countByStatus(TravelStatus.PENDING_HR)).thenReturn(2L);
        assertThat(service.pendingActions(hr, Set.of("TRAVEL_MANAGE"))).extracting(PendingAction::title, PendingAction::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Travel requests for a final decision", 2),
                        org.assertj.core.groups.Tuple.tuple("Overdue trip reports", 1));
    }

    @Test
    void headSeesTheirQueueInWaitingForYou() {
        when(staffProfiles.findByUser(head)).thenReturn(Optional.empty());
        when(requests.countByStatusAndHeadApprover(TravelStatus.PENDING_HEAD, head)).thenReturn(3L);

        assertThat(service.pendingActions(head, Set.of())).singleElement()
                .satisfies(a -> assertThat(a.link()).isEqualTo("/travel/approvals"));
    }

    // ---- HR list ----

    @Test
    void manageListFiltersByStatusUnitAndDateAndTotalsTheApprovedCost() {
        TravelRequest a = approvedTrip(TODAY.plusDays(5));
        a.setApprovedAmount(new BigDecimal("200000"));
        TravelRequest b = pending(TravelStatus.PENDING_HR);
        b.setId(41L);
        StaffProfile other = StaffProfile.builder().user(user(8L, "Uche", "Eze")).staffNumber("UI/9").build();
        other.setId(11L);
        TravelRequest c = pending(TravelStatus.APPROVED);
        c.setId(42L);
        c.setStaffProfile(other);
        c.setApprovedAmount(new BigDecimal("50000"));
        when(requests.findTop1000ByOrderByDepartureDateDescIdDesc()).thenReturn(List.of(a, b, c));

        ManageList all = service.manage(null, null, null, null);
        assertThat(all.totals().count()).isEqualTo(3);
        assertThat(all.totals().approved()).isEqualByComparingTo("250000");

        ManageList faculty = service.manage(TravelStatus.APPROVED, 100L, null, null); // includes sub-units
        assertThat(faculty.requests()).extracting(TravelResponse::id).containsExactly(a.getId());
        assertThat(faculty.totals().approved()).isEqualByComparingTo("200000");

        ManageList later = service.manage(null, null, TODAY.plusDays(30), null);
        assertThat(later.requests()).isEmpty();
    }

    // ---- helpers ----

    private TravelInput input(LocalDate from, LocalDate to) {
        return new TravelInput(TravelPurpose.CONFERENCE, "Present a paper", "Lagos", false, from, to, TransportMode.AIR,
                "TETFund", List.of(new CostLineInput(CostCategory.TRANSPORT, "Flight", new BigDecimal("150000")),
                        new CostLineInput(CostCategory.ACCOMMODATION, null, new BigDecimal("200000"))));
    }

    private TravelRequest pending(TravelStatus status) {
        TravelRequest r = TravelRequest.builder().staffProfile(ada).purpose(TravelPurpose.CONFERENCE).purposeDetails("Paper")
                .destination("Lagos").departureDate(TODAY.plusDays(10)).returnDate(TODAY.plusDays(14))
                .transportMode(TransportMode.AIR).fundingSource("TETFund").estimatedCost(new BigDecimal("350000.00"))
                .costLines(new ArrayList<>()).headApprover(head).status(status).build();
        r.setId(40L);
        lenient().when(requests.findById(40L)).thenReturn(Optional.of(r));
        return r;
    }

    private TravelRequest approvedTrip(LocalDate returnDate) {
        TravelRequest r = pending(TravelStatus.APPROVED);
        r.setDepartureDate(returnDate.minusDays(3));
        r.setReturnDate(returnDate);
        r.setApprovedAmount(new BigDecimal("300000"));
        return r;
    }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase() + "@uni.edu").firstName(first).lastName(last).build();
        u.setId(id);
        return u;
    }
}
