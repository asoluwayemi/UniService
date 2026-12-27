package com.uniservice.visitors;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.visitors.config.VisitorProperties;
import com.uniservice.visitors.dto.VisitorDtos.*;
import com.uniservice.visitors.entity.*;
import com.uniservice.visitors.repository.DeniedVisitorRepository;
import com.uniservice.visitors.repository.VisitEntryRepository;
import com.uniservice.visitors.repository.VisitRepository;
import com.uniservice.visitors.service.VisitorRetentionJob;
import com.uniservice.visitors.service.VisitorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VisitorServiceTest {

    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    @Mock private VisitRepository visits;
    @Mock private VisitEntryRepository entries;
    @Mock private DeniedVisitorRepository denied;
    @Mock private UserRepository users;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private NotificationService notifications;
    @Mock private BrandingService branding;

    private VisitorProperties props;
    private User host;
    private User desk;
    private User stranger;

    @BeforeEach
    void setUp() {
        props = new VisitorProperties();
        host = user(5L, "Ada", "Obi");
        desk = user(9L, "Femi", "Gate");
        stranger = user(11L, "Tunde", "Bako");
        lenient().when(visits.save(any())).thenAnswer(inv -> {
            Visit v = inv.getArgument(0);
            if (v.getId() == null) v.setId(40L);
            return v;
        });
        lenient().when(entries.save(any())).thenAnswer(inv -> {
            VisitEntry e = inv.getArgument(0);
            if (e.getId() == null) e.setId(80L);
            return e;
        });
        lenient().when(denied.findByActiveTrueOrderByFullNameAsc()).thenReturn(List.of());
    }

    private VisitorService serviceAt(LocalTime time) {
        Clock clock = Clock.fixed(TODAY.atTime(time).atZone(LAGOS).toInstant(), LAGOS);
        return new VisitorService(visits, entries, denied, users, staffProfiles, notifications, branding, props, clock);
    }

    private VisitorService service() { return serviceAt(LocalTime.of(10, 0)); }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase() + "@uni.edu").firstName(first).lastName(last).build();
        u.setId(id);
        u.setEnabled(true);
        return u;
    }

    private Visit visit(VisitStatus status, LocalDate from, LocalDate to) {
        Visit v = Visit.builder().visitCode("V-7K3Q").visitorName("Chidi Eze").visitorPhone("0803 123 4567")
                .organisation("Acme Ltd").purpose("Meeting").host(host).hostName("Ada Obi").building("Senate Building")
                .visitDate(from).endDate(to).status(status).registeredBy("Ada Obi").build();
        v.setId(40L);
        return v;
    }

    private static VisitRequest request(LocalDate from, LocalDate to) {
        return new VisitRequest("Chidi Eze", "08031234567", "Acme Ltd", "Project meeting", "Senate Building", "Room 12",
                from, to, LocalTime.of(11, 0), "lag-123-xy");
    }

    private static CheckInRequest checkIn() { return new CheckInRequest(IdType.NATIONAL_ID, null, false, null); }

    // ---- codes ----

    @Test
    void visitCodesHaveTheShortFormAndSkipCodesAlreadyInUse() {
        when(visits.existsByVisitCode(anyString())).thenReturn(true, true, false);

        VisitResponse r = service().register(request(TODAY, null), host);

        assertThat(r.visitCode()).matches("V-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{4}");
        verify(visits, times(3)).existsByVisitCode(anyString());
        assertThat(r.endDate()).isEqualTo(TODAY);
        assertThat(r.vehiclePlate()).isEqualTo("LAG-123-XY");
        assertThat(r.hostName()).isEqualTo("Ada Obi");
        assertThat(r.stage()).isEqualTo("EXPECTED");
    }

    @Test
    void givesUpWhenNoFreeCodeIsFound() {
        when(visits.existsByVisitCode(anyString())).thenReturn(true);
        assertThatThrownBy(() -> service().register(request(TODAY, null), host)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void registrationChecksTheDates() {
        VisitorService s = service();
        assertThatThrownBy(() -> s.register(request(TODAY.minusDays(1), null), host)).hasMessageContaining("past");
        assertThatThrownBy(() -> s.register(request(TODAY.plusDays(3), TODAY.plusDays(1)), host)).hasMessageContaining("before the first day");
        assertThatThrownBy(() -> s.register(request(TODAY, TODAY.plusDays(91)), host)).hasMessageContaining("at most 90 days");
    }

    // ---- check-in and check-out ----

    @Test
    void checkInRecordsTheEntryAndTellsTheHost() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY.minusDays(1), TODAY.plusDays(2));
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(v)).thenReturn(Optional.empty());
        when(entries.countByVisit(v)).thenReturn(1L);

        VisitResponse r = service().checkIn(40L, checkIn(), null, desk);

        ArgumentCaptor<VisitEntry> saved = ArgumentCaptor.forClass(VisitEntry.class);
        verify(entries).save(saved.capture());
        assertThat(saved.getValue().getBadgeNumber()).isEqualTo("V-7K3Q-2");
        assertThat(saved.getValue().getCheckedInBy()).isEqualTo("Femi Gate");
        assertThat(saved.getValue().getIdType()).isEqualTo(IdType.NATIONAL_ID);
        assertThat(r.stage()).isEqualTo("ON_SITE");
        verify(notifications).notify(eq(host), contains("Chidi Eze has arrived at reception, Senate Building (10:00)"), eq("/my-visitors"));
    }

    @Test
    void checkInUsesTheBadgeNumberTheDeskGives() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(v)).thenReturn(Optional.empty());

        service().checkIn(40L, new CheckInRequest(IdType.PASSPORT, " b-17 ", false, null), null, desk);

        verify(entries).save(argThat(e -> e.getBadgeNumber().equals("B-17")));
    }

    @Test
    void cannotCheckInOnTheWrongDayTwiceOrWhenCancelled() {
        VisitorService s = service();
        Visit tomorrow = visit(VisitStatus.SCHEDULED, TODAY.plusDays(1), TODAY.plusDays(1));
        when(visits.findById(40L)).thenReturn(Optional.of(tomorrow));
        assertThatThrownBy(() -> s.checkIn(40L, checkIn(), null, desk)).hasMessageContaining("booked for 22 Dec 2026, not today");

        Visit onSite = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(onSite));
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(onSite)).thenReturn(Optional.of(new VisitEntry()));
        assertThatThrownBy(() -> s.checkIn(40L, checkIn(), null, desk)).hasMessageContaining("already checked in");

        Visit cancelled = visit(VisitStatus.CANCELLED, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(cancelled));
        assertThatThrownBy(() -> s.checkIn(40L, checkIn(), null, desk)).hasMessageContaining("cancelled");
        verify(entries, never()).save(any());
    }

    @Test
    void checkOutClosesTheEntryOnce() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        VisitEntry e = VisitEntry.builder().visit(v).checkedInAt(TODAY.atTime(9, 0).atZone(LAGOS).toInstant())
                .idType(IdType.NONE).badgeNumber("B-1").checkedInBy("Femi Gate").build();
        e.setId(80L);
        when(entries.findById(80L)).thenReturn(Optional.of(e));
        when(entries.findByVisitOrderByCheckedInAtAsc(v)).thenReturn(List.of(e));

        VisitResponse r = service().checkOut(80L, desk);

        assertThat(e.getCheckedOutAt()).isEqualTo(TODAY.atTime(10, 0).atZone(LAGOS).toInstant());
        assertThat(e.getCheckedOutBy()).isEqualTo("Femi Gate");
        assertThat(r.stage()).isEqualTo("LEFT");
        assertThatThrownBy(() -> service().checkOut(80L, desk)).hasMessageContaining("already been checked out");
    }

    @Test
    void hostCannotCancelWhileTheVisitorIsOnSiteAndOnlyTheHostCanCancel() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        assertThatThrownBy(() -> service().cancel(40L, stranger)).isInstanceOf(AccessDeniedException.class);
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(v)).thenReturn(Optional.of(new VisitEntry()));
        assertThatThrownBy(() -> service().cancel(40L, host)).hasMessageContaining("check them out first");
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(v)).thenReturn(Optional.empty());
        assertThat(service().cancel(40L, host).status()).isEqualTo(VisitStatus.CANCELLED);
    }

    // ---- walk-ins ----

    @Test
    void walkInWaitsForTheHostWhoIsAskedToConfirm() {
        when(users.findById(5L)).thenReturn(Optional.of(host));
        VisitorService s = service();

        VisitResponse r = s.walkIn(new WalkInRequest("Chidi Eze", null, "Acme Ltd", "Delivery", 5L, "Senate Building", null, null), desk);

        assertThat(r.walkIn()).isTrue();
        assertThat(r.status()).isEqualTo(VisitStatus.AWAITING_HOST);
        assertThat(r.visitDate()).isEqualTo(TODAY);
        assertThat(r.registeredBy()).isEqualTo("Femi Gate");
        verify(notifications).notify(eq(host), contains("Chidi Eze (Acme Ltd) is at reception"), eq("/my-visitors"));

        Visit v = visit(VisitStatus.AWAITING_HOST, TODAY, TODAY);
        v.setWalkIn(true);
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        assertThatThrownBy(() -> s.checkIn(40L, checkIn(), null, desk)).hasMessageContaining("Waiting for Ada Obi to confirm");
        assertThatThrownBy(() -> s.decideWalkIn(40L, true, stranger)).isInstanceOf(AccessDeniedException.class);

        when(visits.findByHostAndStatus(host, VisitStatus.AWAITING_HOST)).thenReturn(List.of(v));
        List<PendingAction> waiting = s.pendingActions(host, Set.of());
        assertThat(waiting).singleElement().satisfies(a -> {
            assertThat(a.title()).isEqualTo("Confirm your visitor: Chidi Eze");
            assertThat(a.link()).isEqualTo("/my-visitors");
        });

        assertThat(s.decideWalkIn(40L, true, host).status()).isEqualTo(VisitStatus.SCHEDULED);
        assertThat(v.getHostDecidedAt()).isNotNull();
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(v)).thenReturn(Optional.empty());
        assertThat(s.checkIn(40L, checkIn(), null, desk).stage()).isEqualTo("ON_SITE");
        assertThatThrownBy(() -> s.decideWalkIn(40L, false, host)).hasMessageContaining("not waiting");
    }

    @Test
    void aDeclinedWalkInCannotBeCheckedIn() {
        Visit v = visit(VisitStatus.AWAITING_HOST, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        VisitorService s = service();
        assertThat(s.decideWalkIn(40L, false, host).status()).isEqualTo(VisitStatus.HOST_DECLINED);
        assertThatThrownBy(() -> s.checkIn(40L, checkIn(), null, desk)).hasMessageContaining("Ada Obi declined");
    }

    @Test
    void walkInNeedsAnActiveHost() {
        User gone = user(6L, "Old", "Staff");
        gone.setEnabled(false);
        when(users.findById(6L)).thenReturn(Optional.of(gone));
        assertThatThrownBy(() -> service().walkIn(new WalkInRequest("X Y", null, null, "Visit", 6L, "Senate", null, null), desk))
                .isInstanceOf(NoSuchElementException.class);
    }

    // ---- denied-entry list ----

    @Test
    void deniedVisitorIsStoppedWithAClearWarningUntilSecurityOverridesWithAReason() {
        DeniedVisitor d = DeniedVisitor.builder().fullName("Someone Else").phone("+234 803 123 4567")
                .reason("Threatened staff in March").addedBy("Security").build();
        d.setId(3L);
        when(denied.findByActiveTrueOrderByFullNameAsc()).thenReturn(List.of(d));
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        when(entries.findFirstByVisitAndCheckedOutAtIsNull(v)).thenReturn(Optional.empty());
        VisitorService s = service();

        assertThatThrownBy(() -> s.checkIn(40L, checkIn(), null, desk))
                .hasMessageContaining("Warning: Chidi Eze matches the denied-entry list")
                .hasMessageContaining("Threatened staff in March");
        assertThatThrownBy(() -> s.checkIn(40L, new CheckInRequest(IdType.NATIONAL_ID, null, true, "  "), null, desk))
                .hasMessageContaining("denied-entry list");
        verify(entries, never()).save(any());

        VisitResponse r = s.checkIn(40L, new CheckInRequest(IdType.NATIONAL_ID, null, true, "Cleared by CSO"), null, desk);
        verify(entries).save(argThat(e -> "Cleared by CSO".equals(e.getDeniedOverrideReason())));
        assertThat(r.deniedMatches()).extracting(DeniedMatch::reason).containsExactly("Threatened staff in March");
    }

    @Test
    void deniedListMatchesNamesIgnoringCaseAndSpacingButHostsNeverSeeIt() {
        DeniedVisitor d = DeniedVisitor.builder().fullName("CHIDI  eze.").reason("Banned").addedBy("Security").build();
        d.setId(3L);
        when(denied.findByActiveTrueOrderByFullNameAsc()).thenReturn(List.of(d));
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        v.setVisitorPhone(null);
        when(visits.findCovering(TODAY)).thenReturn(List.of(v));
        when(visits.findByHostAndEndDateGreaterThanEqualOrderByVisitDateAscIdAsc(host, TODAY)).thenReturn(List.of(v));

        assertThat(service().expectedToday()).singleElement().satisfies(x -> assertThat(x.deniedMatches()).hasSize(1));
        assertThat(service().mine(host, false)).singleElement().satisfies(x -> assertThat(x.deniedMatches()).isEmpty());
    }

    @Test
    void removingFromTheDeniedListKeepsWhoRemovedIt() {
        DeniedVisitor d = DeniedVisitor.builder().fullName("A B").reason("r").addedBy("Security").active(true).build();
        when(denied.findById(3L)).thenReturn(Optional.of(d));
        DeniedResponse r = service().removeDenied(3L, desk);
        assertThat(r.active()).isFalse();
        assertThat(r.removedBy()).isEqualTo("Femi Gate");
        assertThatThrownBy(() -> service().removeDenied(3L, desk)).hasMessageContaining("no longer on the list");
    }

    // ---- photos ----

    @Test
    void onlyTheDeskAndTheHostCanSeeTheCheckInPhoto() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        VisitEntry e = VisitEntry.builder().visit(v).checkedInAt(Instant.now()).idType(IdType.NONE).badgeNumber("B")
                .checkedInBy("Femi").photo(new byte[]{1, 2, 3}).build();
        when(entries.findById(80L)).thenReturn(Optional.of(e));
        VisitorService s = service();

        assertThat(s.entryPhoto(80L, desk, true)).containsExactly(1, 2, 3);
        assertThat(s.entryPhoto(80L, host, false)).containsExactly(1, 2, 3);
        assertThatThrownBy(() -> s.entryPhoto(80L, stranger, false)).isInstanceOf(AccessDeniedException.class);

        e.setPhoto(null);
        assertThatThrownBy(() -> s.entryPhoto(80L, host, false)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void onlyTheHostGetsTheQrCode() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        when(visits.findById(40L)).thenReturn(Optional.of(v));
        byte[] png = service().qrPng(40L, host);
        assertThat(png).startsWith(0x89, 'P', 'N', 'G');
        assertThatThrownBy(() -> service().qrPng(40L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- lists, overstays, reports ----

    @Test
    void visitorsStillInAfterClosingTimeAreOverstaying() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY.minusDays(1), TODAY);
        VisitEntry morning = entry(v, TODAY.atTime(9, 0), null);
        VisitEntry yesterday = entry(v, TODAY.minusDays(1).atTime(9, 0), null);
        VisitEntry evening = entry(v, TODAY.atTime(19, 0), null);
        when(entries.findOnSite()).thenReturn(List.of(morning, yesterday, evening));

        List<OnSiteResponse> before = serviceAt(LocalTime.of(17, 59)).onSite();
        assertThat(before).extracting(o -> o.entry().overstay()).containsExactly(false, true, false);

        List<OnSiteResponse> after = serviceAt(LocalTime.of(20, 0)).onSite();
        assertThat(after).extracting(o -> o.entry().overstay()).containsExactly(true, true, false);
        assertThat(serviceAt(LocalTime.of(20, 0)).pendingActions(desk, Set.of(VisitorService.DESK)))
                .singleElement().satisfies(a -> assertThat(a.count()).isEqualTo(2));
    }

    @Test
    void reportCountsByDayAndBuildingAndCsvIsSafeForSpreadsheets() {
        Visit a = visit(VisitStatus.SCHEDULED, TODAY.minusDays(1), TODAY);
        a.setVisitorName("=HYPERLINK(\"x\")");
        Visit b = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        b.setBuilding("Library");
        List<VisitEntry> found = List.of(
                entry(a, TODAY.minusDays(1).atTime(9, 0), TODAY.minusDays(1).atTime(10, 0)),
                entry(a, TODAY.atTime(9, 0), TODAY.atTime(18, 30)),
                entry(b, TODAY.atTime(9, 30), null));
        when(entries.findCheckedInBetween(any(), any())).thenReturn(found);
        VisitorService s = service();

        Report r = s.report(TODAY.minusDays(1), TODAY);
        assertThat(r.totalEntries()).isEqualTo(3);
        assertThat(r.overstays()).isEqualTo(1);
        assertThat(r.byDay()).containsExactly(new DayCount(TODAY.minusDays(1), 1), new DayCount(TODAY, 2));
        assertThat(r.byBuilding()).containsExactly(new BuildingCount("Senate Building", 2), new BuildingCount("Library", 1));
        verify(entries).findCheckedInBetween(TODAY.minusDays(1).atStartOfDay(LAGOS).toInstant(), TODAY.plusDays(1).atStartOfDay(LAGOS).toInstant());

        String csv = new String(s.csv(TODAY.minusDays(1), TODAY), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFFDate,Visit code,Visitor");
        assertThat(csv).contains("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(csv.split("\r\n")).hasSize(4);
        assertThatThrownBy(() -> s.report(TODAY, TODAY.minusDays(1))).hasMessageContaining("cannot be before");
    }

    @Test
    void searchMatchesCodeNameAndPhoneWithoutPuttingThemInUrls() {
        when(visits.search(anyString(), anyString(), anyString(), anyString(), any())).thenReturn(List.of());
        VisitorService s = service();

        s.search("v7k3q");
        verify(visits).search(eq("V-7K3Q"), eq("%v7k3q%"), eq(""), eq("%%"), any());
        s.search("0803 123");
        verify(visits).search(eq(""), eq("%0803 123%"), eq("0803123"), eq("%0803123%"), any());
        assertThatThrownBy(() -> s.search("a")).hasMessageContaining("at least 2");
    }

    @Test
    void badgeIsAPdf() {
        Visit v = visit(VisitStatus.SCHEDULED, TODAY, TODAY);
        VisitEntry e = entry(v, TODAY.atTime(9, 0), null);
        e.setId(80L);
        when(entries.findById(80L)).thenReturn(Optional.of(e));
        when(branding.branding()).thenReturn(new Branding("University of Ibadan", "UI", null, "#0f766e", null, null, null, null));
        when(branding.logo()).thenThrow(new NoSuchElementException());

        VisitorService.NamedFile pdf = service().badge(80L);

        assertThat(pdf.fileName()).isEqualTo("visitor-badge-B-1.pdf");
        assertThat(new String(pdf.bytes(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    // ---- retention ----

    @Test
    void retentionDeletesVisitsOlderThanTheSetPeriod() {
        props.setRetentionMonths(12);
        when(visits.deleteEndedBefore(any())).thenReturn(4);

        assertThat(service().purgeExpired()).isEqualTo(4);

        verify(entries).deleteForVisitsEndedBefore(LocalDate.of(2025, 12, 21));
        verify(visits).deleteEndedBefore(LocalDate.of(2025, 12, 21));
    }

    @Test
    void retentionJobRunsThePurgeAndSurvivesFailures() {
        VisitorService s = mock(VisitorService.class);
        when(s.purgeExpired()).thenReturn(2).thenThrow(new RuntimeException("db down"));
        VisitorRetentionJob job = new VisitorRetentionJob(s);
        job.run();
        job.run();
        verify(s, times(2)).purgeExpired();
    }

    private static VisitEntry entry(Visit v, LocalDateTime in, LocalDateTime out) {
        return VisitEntry.builder().visit(v).checkedInAt(in.atZone(LAGOS).toInstant())
                .checkedOutAt(out == null ? null : out.atZone(LAGOS).toInstant())
                .idType(IdType.NATIONAL_ID).badgeNumber("B-1").checkedInBy("Femi Gate").build();
    }
}
