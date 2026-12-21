package com.uniservice.announcements.service;

import com.uniservice.announcements.dto.AnnouncementDtos.*;
import com.uniservice.announcements.entity.*;
import com.uniservice.announcements.repository.AnnouncementReadRepository;
import com.uniservice.announcements.repository.AnnouncementRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AnnouncementService {

    static final String LINK = "/announcements";

    private final AnnouncementRepository announcements;
    private final AnnouncementReadRepository reads;
    private final OrgUnitRepository orgUnits;
    private final StaffProfileRepository staffProfiles;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public Feed feed(User user) {
        List<Announcement> visible = visibleTo(user);
        Map<Long, AnnouncementRead> mine = readsOf(user);
        List<FeedItem> items = visible.stream().map(a -> {
            AnnouncementRead r = mine.get(a.getId());
            return new FeedItem(a.getId(), a.getTitle(), a.getBody(), a.getCategory(), audienceLabel(a), a.isPinned(),
                    a.isRequiresAcknowledgement(), a.getPublishedAt(), a.getPublishedBy(), a.getExpiresOn(),
                    r != null, r == null ? null : r.getAcknowledgedAt());
        }).toList();
        long unread = items.stream().filter(i -> !i.read()).count();
        long toAck = items.stream().filter(i -> i.requiresAcknowledgement() && i.acknowledgedAt() == null).count();
        return new Feed(items, unread, toAck);
    }

    /** Marks every announcement the person can currently see as read. */
    @Transactional
    public Feed markAllRead(User user) {
        Map<Long, AnnouncementRead> mine = readsOf(user);
        Instant now = clock.instant();
        for (Announcement a : visibleTo(user)) {
            if (!mine.containsKey(a.getId())) {
                reads.save(AnnouncementRead.builder().announcement(a).user(user).readAt(now).build());
            }
        }
        return feed(user);
    }

    @Transactional
    public Feed acknowledge(Long id, User user) {
        Announcement a = find(id);
        if (!a.isLiveOn(today()) || !reaches(a, staffProfiles.findByUser(user))) {
            throw new NoSuchElementException("Announcement not found");
        }
        if (!a.isRequiresAcknowledgement()) {
            throw new IllegalArgumentException("This announcement does not ask you to confirm reading it");
        }
        Instant now = clock.instant();
        AnnouncementRead r = reads.findByAnnouncementAndUser(a, user)
                .orElseGet(() -> AnnouncementRead.builder().announcement(a).user(user).readAt(now).build());
        if (r.getAcknowledgedAt() == null) r.setAcknowledgedAt(now);
        reads.save(r);
        return feed(user);
    }

    /** Titles of live announcements the person still has to confirm, for the "Waiting for you" list. */
    @Transactional(readOnly = true)
    public List<String> awaitingAcknowledgement(User user) {
        Map<Long, AnnouncementRead> mine = readsOf(user);
        return visibleTo(user).stream()
                .filter(Announcement::isRequiresAcknowledgement)
                .filter(a -> mine.get(a.getId()) == null || mine.get(a.getId()).getAcknowledgedAt() == null)
                .map(Announcement::getTitle)
                .toList();
    }

    private List<Announcement> visibleTo(User user) {
        LocalDate today = today();
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);
        return announcements.findByStatusOrderByPublishedAtDesc(AnnouncementStatus.PUBLISHED).stream()
                .filter(a -> a.isLiveOn(today) && reaches(a, profile))
                .sorted(Comparator.comparing(Announcement::isPinned).reversed()
                        .thenComparing(Announcement::getPublishedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private Map<Long, AnnouncementRead> readsOf(User user) {
        return reads.findByUser(user).stream()
                .collect(Collectors.toMap(r -> r.getAnnouncement().getId(), Function.identity(), (x, y) -> x));
    }

    /**
     * Whether an announcement is meant for this person. Someone with no staff record only sees announcements to all
     * staff. A unit includes every unit below it.
     */
    static boolean reaches(Announcement a, Optional<StaffProfile> profile) {
        return reaches(a.getAudienceCategory(), a.getUnits(), profile);
    }

    /** The same audience rule for anything else aimed at staff by category and units (surveys, for example). */
    public static boolean reaches(StaffCategory audienceCategory, Collection<OrgUnit> units, Optional<StaffProfile> profile) {
        if (profile.isEmpty()) {
            return audienceCategory == null && units.isEmpty();
        }
        StaffProfile p = profile.get();
        if (audienceCategory != null && audienceCategory != p.getCategory()) return false;
        if (units.isEmpty()) return true;
        Set<Long> targets = units.stream().map(OrgUnit::getId).collect(Collectors.toSet());
        Set<Long> seen = new HashSet<>();
        for (OrgUnit u = p.getOrgUnit(); u != null && seen.add(u.getId()); u = u.getParent()) {
            if (targets.contains(u.getId())) return true;
        }
        return false;
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return orgUnits.findAll().stream()
                .filter(u -> u.getStatus() == OrgUnitStatus.ACTIVE)
                .map(AnnouncementService::unitOption)
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ManagedAnnouncement> list() {
        Map<Long, long[]> counts = new HashMap<>();
        for (Object[] row : reads.countsByAnnouncement()) {
            counts.put(((Number) row[0]).longValue(), new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()});
        }
        return announcements.findTop300ByOrderByCreatedAtDesc().stream()
                .map(a -> toManaged(a, counts.getOrDefault(a.getId(), new long[]{0, 0})))
                .toList();
    }

    @Transactional
    public ManagedAnnouncement create(AnnouncementRequest req, User user) {
        Announcement a = new Announcement();
        apply(a, req);
        a = announcements.save(a);
        if (req.publish()) publish(a, user);
        return toManaged(a, new long[]{0, 0});
    }

    @Transactional
    public ManagedAnnouncement update(Long id, AnnouncementRequest req, User user) {
        Announcement a = find(id);
        if (a.getStatus() == AnnouncementStatus.WITHDRAWN) {
            throw new IllegalArgumentException("A withdrawn announcement cannot be changed");
        }
        apply(a, req);
        if (req.publish() && a.getStatus() == AnnouncementStatus.DRAFT) publish(a, user);
        return toManaged(a, countsFor(a));
    }

    @Transactional
    public ManagedAnnouncement publish(Long id, User user) {
        Announcement a = find(id);
        if (a.getStatus() != AnnouncementStatus.DRAFT) {
            throw new IllegalArgumentException("Only a draft can be published");
        }
        if (a.getExpiresOn() != null && a.getExpiresOn().isBefore(today())) {
            throw new IllegalArgumentException("The end date has already passed");
        }
        publish(a, user);
        return toManaged(a, new long[]{0, 0});
    }

    private void publish(Announcement a, User user) {
        a.setStatus(AnnouncementStatus.PUBLISHED);
        a.setPublishedAt(clock.instant());
        a.setPublishedBy(displayName(user));
        String message = (a.isRequiresAcknowledgement() ? "Please read and confirm: " : "New announcement: ") + a.getTitle();
        for (StaffProfile s : audience(a)) {
            if (s.getUser() != null && s.getUser().isEnabled()) {
                notifications.notify(s.getUser(), message, LINK);
            }
        }
    }

    @Transactional
    public ManagedAnnouncement withdraw(Long id, User user) {
        Announcement a = find(id);
        if (a.getStatus() != AnnouncementStatus.PUBLISHED) {
            throw new IllegalArgumentException("Only a published announcement can be withdrawn");
        }
        a.setStatus(AnnouncementStatus.WITHDRAWN);
        a.setWithdrawnAt(clock.instant());
        a.setWithdrawnBy(displayName(user));
        return toManaged(a, countsFor(a));
    }

    @Transactional
    public void deleteDraft(Long id) {
        Announcement a = find(id);
        if (a.getStatus() != AnnouncementStatus.DRAFT) {
            throw new IllegalArgumentException("Only a draft can be deleted; withdraw a published announcement instead");
        }
        announcements.delete(a);
    }

    @Transactional(readOnly = true)
    public Report report(Long id) {
        Announcement a = find(id);
        Map<Long, AnnouncementRead> byUser = reads.findByAnnouncement(a).stream()
                .collect(Collectors.toMap(r -> r.getUser().getId(), Function.identity(), (x, y) -> x));
        List<ReaderRow> rows = audience(a).stream().map(s -> {
            AnnouncementRead r = s.getUser() == null ? null : byUser.get(s.getUser().getId());
            return new ReaderRow(staffName(s), s.getStaffNumber(), s.getOrgUnit() == null ? null : s.getOrgUnit().getName(),
                    r == null ? null : r.getReadAt(), r == null ? null : r.getAcknowledgedAt());
        }).sorted(Comparator.comparing((ReaderRow r) -> a.isRequiresAcknowledgement() ? r.acknowledgedAt() != null : r.readAt() != null)
                .thenComparing(ReaderRow::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
        long read = rows.stream().filter(r -> r.readAt() != null).count();
        long acked = rows.stream().filter(r -> r.acknowledgedAt() != null).count();
        return new Report(a.getId(), a.getTitle(), a.isRequiresAcknowledgement(), rows.size(), read, acked, rows);
    }

    /** Staff still in service whom the announcement is for. */
    private List<StaffProfile> audience(Announcement a) {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(s -> reaches(a, Optional.of(s)))
                .toList();
    }

    private void apply(Announcement a, AnnouncementRequest req) {
        if (req.expiresOn() != null && req.expiresOn().isBefore(today())) {
            throw new IllegalArgumentException("The end date has already passed");
        }
        List<Long> ids = req.unitIds() == null ? List.of() : req.unitIds().stream().filter(Objects::nonNull).distinct().toList();
        List<OrgUnit> units = ids.isEmpty() ? List.of() : orgUnits.findAllById(ids);
        if (units.size() != ids.size()) throw new IllegalArgumentException("One of the chosen units no longer exists");
        a.setTitle(req.title().trim());
        a.setBody(req.body().strip());
        a.setCategory(req.category());
        a.setAudienceCategory(req.audienceCategory());
        a.setUnits(new HashSet<>(units));
        a.setRequiresAcknowledgement(req.requiresAcknowledgement());
        a.setPinned(req.pinned());
        a.setExpiresOn(req.expiresOn());
    }

    private long[] countsFor(Announcement a) {
        List<AnnouncementRead> all = reads.findByAnnouncement(a);
        return new long[]{all.size(), all.stream().filter(r -> r.getAcknowledgedAt() != null).count()};
    }

    private ManagedAnnouncement toManaged(Announcement a, long[] counts) {
        List<UnitOption> units = a.getUnits().stream().map(AnnouncementService::unitOption)
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        boolean expired = a.getExpiresOn() != null && a.getExpiresOn().isBefore(today());
        return new ManagedAnnouncement(a.getId(), a.getTitle(), a.getBody(), a.getCategory(), a.getAudienceCategory(),
                units, audienceLabel(a), a.isRequiresAcknowledgement(), a.isPinned(), a.getStatus(), a.getExpiresOn(),
                expired, a.getCreatedAt(), a.getPublishedAt(), a.getPublishedBy(), a.getWithdrawnAt(), a.getWithdrawnBy(),
                counts[0], counts[1]);
    }

    static String audienceLabel(Announcement a) {
        String who = a.getAudienceCategory() == null ? "All staff"
                : a.getAudienceCategory() == StaffCategory.ACADEMIC ? "Academic staff" : "Non-academic staff";
        if (a.getUnits().isEmpty()) return who;
        String where = a.getUnits().stream().map(OrgUnit::getName).sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.joining(", "));
        return who + " in " + where;
    }

    private static UnitOption unitOption(OrgUnit u) {
        return new UnitOption(u.getId(), u.getName(), u.getType() == null ? null : u.getType().name());
    }

    private static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private Announcement find(Long id) {
        return announcements.findById(id).orElseThrow(() -> new NoSuchElementException("Announcement not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
