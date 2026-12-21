package com.uniservice.property;

import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.property.dto.PropertyDtos.*;
import com.uniservice.property.entity.*;
import com.uniservice.property.repository.PropertyAssignmentRepository;
import com.uniservice.property.repository.PropertyItemRepository;
import com.uniservice.property.service.PropertyService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PropertyServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private PropertyItemRepository items;
    @Mock private PropertyAssignmentRepository assignments;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private NotificationService notifications;

    private PropertyService service;
    private User hr;
    private User adaUser;
    private StaffProfile ada;
    private PropertyItem laptop;

    @BeforeEach
    void setUp() {
        service = new PropertyService(items, assignments, staffProfiles, orgUnits, notifications,
                Clock.fixed(TODAY.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        hr.setFirstName("Hauwa");
        hr.setLastName("Bello");
        adaUser = new User();
        adaUser.setId(1L);
        adaUser.setUsername("ada");
        adaUser.setFirstName("Ada");
        adaUser.setLastName("Obi");
        ada = StaffProfile.builder().user(adaUser).staffNumber("S-1").employmentStatus(EmploymentStatus.ACTIVE).build();
        ada.setId(10L);
        laptop = PropertyItem.builder().tagNumber("LT-1").name("Dell laptop").category(PropertyCategory.LAPTOP)
                .condition(PropertyCondition.GOOD).status(PropertyStatus.IN_STORE).build();
        laptop.setId(5L);
        lenient().when(items.findById(5L)).thenReturn(Optional.of(laptop));
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        lenient().when(items.save(any(PropertyItem.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(assignments.save(any(PropertyAssignment.class))).thenAnswer(i -> {
            PropertyAssignment a = i.getArgument(0);
            if (a.getId() == null) a.setId(70L);
            return a;
        });
    }

    private ItemRequest itemRequest(String tag, PropertyStatus status) {
        return new ItemRequest(tag, " HP printer ", PropertyCategory.OTHER, " ", null, PropertyCondition.NEW,
                "Room 12", null, TODAY.minusYears(1), new BigDecimal("450000.00"), status);
    }

    private PropertyAssignment issued(LocalDate on, LocalDate expected) {
        PropertyAssignment a = PropertyAssignment.builder().item(laptop).staffProfile(ada).issuedOn(on)
                .conditionOut(PropertyCondition.GOOD).expectedReturnOn(expected).issuedBy("Hauwa Bello").build();
        a.setId(70L);
        laptop.setStatus(PropertyStatus.ISSUED);
        return a;
    }

    // ---- register ----

    @Test
    void newItemStartsInStoreWithTidiedFields() {
        ItemResponse r = service.create(itemRequest(" PR-9 ", null), hr);

        assertThat(r.tagNumber()).isEqualTo("PR-9");
        assertThat(r.name()).isEqualTo("HP printer");
        assertThat(r.serialNumber()).isNull();
        assertThat(r.status()).isEqualTo(PropertyStatus.IN_STORE);
        assertThat(r.holder()).isNull();
    }

    @Test
    void tagNumbersAreUnique() {
        when(items.existsByTagNumberIgnoreCase("LT-1")).thenReturn(true);
        assertThatThrownBy(() -> service.create(itemRequest("LT-1", null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tag LT-1");

        when(items.existsByTagNumberIgnoreCaseAndIdNot("PR-9", 5L)).thenReturn(true);
        assertThatThrownBy(() -> service.update(5L, itemRequest("PR-9", null), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void itemCannotBeCreatedOrEditedIntoIssued() {
        assertThatThrownBy(() -> service.create(itemRequest("PR-9", PropertyStatus.ISSUED), hr))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.update(5L, itemRequest("LT-1", PropertyStatus.ISSUED), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Issue");
    }

    @Test
    void issuedItemStatusCannotBeChangedByEditing() {
        laptop.setStatus(PropertyStatus.ISSUED);
        assertThatThrownBy(() -> service.update(5L, itemRequest("LT-1", PropertyStatus.DISPOSED), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("return");

        // Editing other details of an issued item is fine.
        ItemResponse r = service.update(5L, itemRequest("LT-1", null), hr);
        assertThat(r.status()).isEqualTo(PropertyStatus.ISSUED);
    }

    @Test
    void itemInStoreCanBeSentForRepairOrDisposed() {
        assertThat(service.update(5L, itemRequest("LT-1", PropertyStatus.DISPOSED), hr).status())
                .isEqualTo(PropertyStatus.DISPOSED);
    }

    @Test
    void purchaseDateCannotBeInTheFuture() {
        ItemRequest req = new ItemRequest("PR-9", "Printer", PropertyCategory.OTHER, null, null, PropertyCondition.NEW,
                null, null, TODAY.plusDays(1), null, null);
        assertThatThrownBy(() -> service.create(req, hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyNeverIssuedItemsCanBeDeleted() {
        when(assignments.existsByItem(laptop)).thenReturn(true);
        assertThatThrownBy(() -> service.delete(5L)).isInstanceOf(IllegalArgumentException.class);
        verify(items, never()).delete(any());

        when(assignments.existsByItem(laptop)).thenReturn(false);
        service.delete(5L);
        verify(items).delete(laptop);
    }

    @Test
    void registerShowsCurrentHolderAndOverdue() {
        PropertyAssignment a = issued(TODAY.minusDays(30), TODAY.minusDays(1));
        PropertyItem chair = PropertyItem.builder().tagNumber("CH-1").name("Chair").category(PropertyCategory.FURNITURE)
                .condition(PropertyCondition.FAIR).build();
        chair.setId(6L);
        when(items.findAllByOrderByTagNumberAsc()).thenReturn(List.of(chair, laptop));
        when(assignments.findByReturnedOnIsNull()).thenReturn(List.of(a));

        List<ItemResponse> list = service.list();

        assertThat(list.get(0).holder()).isNull();
        assertThat(list.get(1).holder().staffName()).isEqualTo("Ada Obi");
        assertThat(list.get(1).holder().overdue()).isTrue();
    }

    @Test
    void unknownItemIsNotFound() {
        when(items.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(99L)).isInstanceOf(NoSuchElementException.class);
    }

    // ---- issue ----

    @Test
    void issuingRecordsTheLoanMarksItemIssuedAndTellsTheStaffMember() {
        AssignmentResponse r = service.issue(5L, new IssueRequest(10L, TODAY, PropertyCondition.FAIR, TODAY.plusMonths(6), "With charger"), hr);

        assertThat(r.staffName()).isEqualTo("Ada Obi");
        assertThat(r.issuedBy()).isEqualTo("Hauwa Bello");
        assertThat(r.conditionOut()).isEqualTo(PropertyCondition.FAIR);
        assertThat(r.returnedOn()).isNull();
        assertThat(laptop.getStatus()).isEqualTo(PropertyStatus.ISSUED);
        assertThat(laptop.getCondition()).isEqualTo(PropertyCondition.FAIR);
        verify(notifications).notify(eq(adaUser), contains("LT-1"), eq("/my-property"));
    }

    @Test
    void onlyItemsInStoreCanBeIssued() {
        laptop.setStatus(PropertyStatus.UNDER_REPAIR);
        assertThatThrownBy(() -> service.issue(5L, new IssueRequest(10L, TODAY, PropertyCondition.GOOD, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("under repair");
        verify(assignments, never()).save(any());
    }

    @Test
    void cannotIssueToSomeoneWhoHasLeft() {
        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThatThrownBy(() -> service.issue(5L, new IssueRequest(10L, TODAY, PropertyCondition.GOOD, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("left");
    }

    @Test
    void issueDatesAreChecked() {
        assertThatThrownBy(() -> service.issue(5L, new IssueRequest(10L, TODAY.plusDays(1), PropertyCondition.GOOD, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("future");
        assertThatThrownBy(() -> service.issue(5L, new IssueRequest(10L, TODAY, PropertyCondition.GOOD, TODAY.minusDays(1), null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("expected return");
    }

    // ---- return ----

    @Test
    void returnClosesTheLoanAndPutsItemBackInStore() {
        PropertyAssignment a = issued(TODAY.minusDays(30), null);
        when(assignments.findFirstByItemAndReturnedOnIsNull(laptop)).thenReturn(Optional.of(a));

        AssignmentResponse r = service.recordReturn(5L, new ReturnRequest(TODAY, PropertyCondition.POOR, null, "Cracked screen"), hr);

        assertThat(r.returnedOn()).isEqualTo(TODAY);
        assertThat(r.conditionIn()).isEqualTo(PropertyCondition.POOR);
        assertThat(r.returnOutcome()).isEqualTo(PropertyStatus.IN_STORE);
        assertThat(r.receivedBy()).isEqualTo("Hauwa Bello");
        assertThat(r.returnNotes()).isEqualTo("Cracked screen");
        assertThat(laptop.getStatus()).isEqualTo(PropertyStatus.IN_STORE);
        assertThat(laptop.getCondition()).isEqualTo(PropertyCondition.POOR);
    }

    @Test
    void returnCanSendItemForRepairOrRecordItLost() {
        PropertyAssignment a = issued(TODAY.minusDays(30), null);
        when(assignments.findFirstByItemAndReturnedOnIsNull(laptop)).thenReturn(Optional.of(a));

        // A lost item has no condition to record.
        service.recordReturn(5L, new ReturnRequest(TODAY, null, PropertyStatus.LOST, "Stolen from car"), hr);

        assertThat(laptop.getStatus()).isEqualTo(PropertyStatus.LOST);
        assertThat(laptop.getCondition()).isEqualTo(PropertyCondition.GOOD);
        assertThat(a.isOpen()).isFalse();
    }

    @Test
    void returnNeedsConditionUnlessLostAndSensibleDates() {
        PropertyAssignment a = issued(TODAY.minusDays(30), null);
        when(assignments.findFirstByItemAndReturnedOnIsNull(laptop)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.recordReturn(5L, new ReturnRequest(TODAY, null, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("condition");
        assertThatThrownBy(() -> service.recordReturn(5L, new ReturnRequest(TODAY.minusDays(31), PropertyCondition.GOOD, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("before the issue date");
        assertThatThrownBy(() -> service.recordReturn(5L, new ReturnRequest(TODAY.plusDays(1), PropertyCondition.GOOD, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("future");
        assertThatThrownBy(() -> service.recordReturn(5L, new ReturnRequest(TODAY, PropertyCondition.GOOD, PropertyStatus.DISPOSED, null), hr))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(a.isOpen()).isTrue();
    }

    @Test
    void cannotReturnAnItemThatIsNotOut() {
        when(assignments.findFirstByItemAndReturnedOnIsNull(laptop)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.recordReturn(5L, new ReturnRequest(TODAY, PropertyCondition.GOOD, null, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not out");
    }

    // ---- history ----

    @Test
    void myPropertyListsItemsStillHeldFirst() {
        PropertyItem key = PropertyItem.builder().tagNumber("KY-7").name("Office key").category(PropertyCategory.KEY).build();
        key.setId(8L);
        PropertyAssignment past = PropertyAssignment.builder().item(key).staffProfile(ada).issuedOn(TODAY.minusDays(5))
                .returnedOn(TODAY.minusDays(1)).build();
        PropertyAssignment current = issued(TODAY.minusDays(60), TODAY.plusDays(10));
        when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        when(assignments.findByStaffProfileOrderByIssuedOnDescIdDesc(ada)).thenReturn(List.of(past, current));

        List<AssignmentResponse> mine = service.mine(adaUser);

        assertThat(mine).extracting(AssignmentResponse::tagNumber).containsExactly("LT-1", "KY-7");
        assertThat(mine.get(0).overdue()).isFalse();
    }

    @Test
    void userWithoutStaffRecordHoldsNothing() {
        when(staffProfiles.findByUser(hr)).thenReturn(Optional.empty());
        assertThat(service.mine(hr)).isEmpty();
    }

    @Test
    void itemHistoryComesFromTheLoans() {
        PropertyAssignment a = issued(TODAY.minusDays(30), null);
        when(assignments.findByItemOrderByIssuedOnDescIdDesc(laptop)).thenReturn(List.of(a));

        assertThat(service.itemHistory(5L)).singleElement().extracting(AssignmentResponse::staffNumber).isEqualTo("S-1");
        assertThat(service.staffHistory(10L)).isEmpty();
    }

    @Test
    void issuedNotificationMentionsReturnDate() {
        service.issue(5L, new IssueRequest(10L, TODAY, PropertyCondition.GOOD, TODAY.plusDays(7), null), hr);
        ArgumentCaptor<String> msg = ArgumentCaptor.forClass(String.class);
        verify(notifications).notify(eq(adaUser), msg.capture(), anyString());
        assertThat(msg.getValue()).contains(TODAY.plusDays(7).toString());
    }
}
