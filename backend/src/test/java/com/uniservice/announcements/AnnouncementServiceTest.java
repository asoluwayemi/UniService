package com.uniservice.announcements;

import com.uniservice.announcements.dto.AnnouncementDtos.*;
import com.uniservice.announcements.entity.*;
import com.uniservice.announcements.repository.AnnouncementReadRepository;
import com.uniservice.announcements.repository.AnnouncementRepository;
import com.uniservice.announcements.service.AnnouncementService;
import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AnnouncementServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00Z");

    @Mock private AnnouncementRepository announcements;
    @Mock private AnnouncementReadRepository reads;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private NotificationService notifications;

    private AnnouncementService service;
    private OrgUnit science;
    private OrgUnit physics;
    private OrgUnit bursary;
    private User ada;      // academic, Physics (inside Science)
    private User bayo;     // non-academic, Bursary
    private User admin;    // no staff record
    private StaffProfile adaProfile;
    private StaffProfile bayoProfile;

    @BeforeEach
    void setUp() {
        service = new AnnouncementService(announcements, reads, orgUnits, staffProfiles, notifications,
                Clock.fixed(NOW, ZoneOffset.UTC));
        science = unit(1L, "Faculty of Science", null);
        physics = unit(2L, "Department of Physics", science);
        bursary = unit(3L, "Bursary", null);
        ada = user(5L, "Ada", "Obi");
        bayo = user(6L, "Bayo", "Ade");
        admin = user(7L, "Sys", "Admin");
        adaProfile = profile(10L, ada, "UI/1", StaffCategory.ACADEMIC, physics);
        bayoProfile = profile(11L, bayo, "UI/2", StaffCategory.NON_ACADEMIC, bursary);
        lenient().when(staffProfiles.findByUser(ada)).thenReturn(Optional.of(adaProfile));
        lenient().when(staffProfiles.findByUser(bayo)).thenReturn(Optional.of(bayoProfile));
        lenient().when(staffProfiles.findByUser(admin)).thenReturn(Optional.empty());
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED))
                .thenReturn(List.of(adaProfile, bayoProfile));
        lenient().when(announcements.save(any())).thenAnswer(inv -> {
            Announcement a = inv.getArgument(0);
            if (a.getId() == null) a.setId(99L);
            return a;
        });
    }

    @Test
    void publishingNotifiesOnlyTheChosenUnitIncludingItsSubUnits() {
        when(orgUnits.findAllById(List.of(1L))).thenReturn(List.of(science));
        User hr = user(9L, "Hauwa", "Bello");

        ManagedAnnouncement saved = service.create(request("Faculty board", List.of(1L), null, true, true), hr);

        assertThat(saved.status()).isEqualTo(AnnouncementStatus.PUBLISHED);
        assertThat(saved.publishedBy()).isEqualTo("Hauwa Bello");
        assertThat(saved.audienceLabel()).isEqualTo("All staff in Faculty of Science");
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(notifications).notify(eq(ada), message.capture(), eq("/announcements"));
        verify(notifications, never()).notify(eq(bayo), anyString(), anyString());
        assertThat(message.getValue()).isEqualTo("Please read and confirm: Faculty board");
    }

    @Test
    void savingADraftNotifiesNobody() {
        ManagedAnnouncement saved = service.create(request("Draft", List.of(), null, false, false), user(9L, "H", "R"));

        assertThat(saved.status()).isEqualTo(AnnouncementStatus.DRAFT);
        verifyNoInteractions(notifications);
    }

    @Test
    void staffCategoryNarrowsTheAudience() {
        Announcement a = published(1L, "Non-academic only", false, false);
        a.setAudienceCategory(StaffCategory.NON_ACADEMIC);
        when(announcements.findByStatusOrderByPublishedAtDesc(AnnouncementStatus.PUBLISHED)).thenReturn(List.of(a));

        assertThat(service.feed(bayo).items()).hasSize(1);
        assertThat(service.feed(ada).items()).isEmpty();
        assertThat(service.feed(admin).items()).isEmpty();
    }

    @Test
    void feedPutsPinnedFirstHidesExpiredAndCountsUnreadAndUnconfirmed() {
        Announcement older = published(1L, "Older pinned", true, false);
        older.setPublishedAt(NOW.minusSeconds(86400 * 3));
        Announcement newer = published(2L, "Newer", false, true);
        Announcement expired = published(3L, "Expired", false, false);
        expired.setExpiresOn(LocalDate.of(2026, 12, 18));
        Announcement elsewhere = published(4L, "Bursary only", false, false);
        elsewhere.getUnits().add(bursary);
        when(announcements.findByStatusOrderByPublishedAtDesc(AnnouncementStatus.PUBLISHED))
                .thenReturn(List.of(newer, older, expired, elsewhere));
        when(reads.findByUser(ada)).thenReturn(List.of(
                AnnouncementRead.builder().announcement(older).user(ada).readAt(NOW).build()));

        Feed feed = service.feed(ada);

        assertThat(feed.items()).extracting(FeedItem::title).containsExactly("Older pinned", "Newer");
        assertThat(feed.items().get(0).read()).isTrue();
        assertThat(feed.unread()).isEqualTo(1);
        assertThat(feed.toAcknowledge()).isEqualTo(1);
    }

    @Test
    void someoneWithoutAStaffRecordSeesAnnouncementsToAllStaff() {
        Announcement all = published(1L, "Holiday", false, false);
        when(announcements.findByStatusOrderByPublishedAtDesc(AnnouncementStatus.PUBLISHED)).thenReturn(List.of(all));

        assertThat(service.feed(admin).items()).extracting(FeedItem::title).containsExactly("Holiday");
    }

    @Test
    void acknowledgingRecordsTheReadAndTheConfirmation() {
        Announcement a = published(1L, "Policy", false, true);
        when(announcements.findById(1L)).thenReturn(Optional.of(a));
        when(reads.findByAnnouncementAndUser(a, ada)).thenReturn(Optional.empty());

        service.acknowledge(1L, ada);

        ArgumentCaptor<AnnouncementRead> saved = ArgumentCaptor.forClass(AnnouncementRead.class);
        verify(reads).save(saved.capture());
        assertThat(saved.getValue().getReadAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getAcknowledgedAt()).isEqualTo(NOW);
    }

    @Test
    void cannotAcknowledgeWhatWasNotSentToYouOrNeedsNoConfirmation() {
        Announcement bursaryOnly = published(1L, "Bursary", false, true);
        bursaryOnly.getUnits().add(bursary);
        Announcement plain = published(2L, "Plain", false, false);
        when(announcements.findById(1L)).thenReturn(Optional.of(bursaryOnly));
        when(announcements.findById(2L)).thenReturn(Optional.of(plain));

        assertThatThrownBy(() -> service.acknowledge(1L, ada)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.acknowledge(2L, ada)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void awaitingAcknowledgementListsOnlyUnconfirmedOnes() {
        Announcement confirmed = published(1L, "Confirmed", false, true);
        Announcement waiting = published(2L, "Waiting", false, true);
        Announcement plain = published(3L, "Plain", false, false);
        when(announcements.findByStatusOrderByPublishedAtDesc(AnnouncementStatus.PUBLISHED))
                .thenReturn(List.of(confirmed, waiting, plain));
        when(reads.findByUser(ada)).thenReturn(List.of(AnnouncementRead.builder().announcement(confirmed).user(ada)
                .readAt(NOW).acknowledgedAt(NOW).build()));

        assertThat(service.awaitingAcknowledgement(ada)).containsExactly("Waiting");
    }

    @Test
    void reportListsWhoHasNotConfirmedFirst() {
        Announcement a = published(1L, "Policy", false, true);
        when(announcements.findById(1L)).thenReturn(Optional.of(a));
        when(reads.findByAnnouncement(a)).thenReturn(List.of(
                AnnouncementRead.builder().announcement(a).user(ada).readAt(NOW).acknowledgedAt(NOW).build()));

        Report report = service.report(1L);

        assertThat(report.audienceSize()).isEqualTo(2);
        assertThat(report.acknowledgedCount()).isEqualTo(1);
        assertThat(report.readers()).extracting(ReaderRow::staffName).containsExactly("Bayo Ade", "Ada Obi");
    }

    @Test
    void onlyDraftsAreDeletedAndOnlyPublishedAreWithdrawn() {
        Announcement live = published(1L, "Live", false, false);
        Announcement draft = Announcement.builder().title("Draft").body("x").category(AnnouncementCategory.GENERAL).build();
        draft.setId(2L);
        when(announcements.findById(1L)).thenReturn(Optional.of(live));
        when(announcements.findById(2L)).thenReturn(Optional.of(draft));

        assertThatThrownBy(() -> service.deleteDraft(1L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.withdraw(2L, admin)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.withdraw(1L, admin).status()).isEqualTo(AnnouncementStatus.WITHDRAWN);
        service.deleteDraft(2L);
        verify(announcements).delete(draft);
    }

    @Test
    void rejectsAPastEndDateAndAMissingUnit() {
        AnnouncementRequest past = new AnnouncementRequest("T", "B", AnnouncementCategory.GENERAL, null, List.of(),
                false, false, LocalDate.of(2026, 12, 1), false);
        assertThatThrownBy(() -> service.create(past, admin)).hasMessageContaining("end date");

        when(orgUnits.findAllById(List.of(42L))).thenReturn(List.of());
        assertThatThrownBy(() -> service.create(request("T", List.of(42L), null, false, false), admin))
                .hasMessageContaining("no longer exists");
    }

    // ---- helpers ----

    private static AnnouncementRequest request(String title, List<Long> units, StaffCategory category, boolean ack, boolean publish) {
        return new AnnouncementRequest(title, "Body text", AnnouncementCategory.CIRCULAR, category, units, ack, false, null, publish);
    }

    private static Announcement published(Long id, String title, boolean pinned, boolean ack) {
        Announcement a = Announcement.builder().title(title).body("Body").category(AnnouncementCategory.GENERAL)
                .pinned(pinned).requiresAcknowledgement(ack).status(AnnouncementStatus.PUBLISHED)
                .publishedAt(NOW.minusSeconds(id)).publishedBy("HR").build();
        a.setId(id);
        return a;
    }

    private static OrgUnit unit(Long id, String name, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).code("U" + id).parent(parent).build();
        u.setId(id);
        return u;
    }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase() + "@uni.edu").firstName(first).lastName(last).build();
        u.setId(id);
        u.setEnabled(true);
        return u;
    }

    private static StaffProfile profile(Long id, User user, String number, StaffCategory category, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(user).staffNumber(number).category(category).orgUnit(unit)
                .employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }
}
