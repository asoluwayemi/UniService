package com.uniservice.visitors.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.idcards.service.PassportPhoto;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.visitors.config.VisitorProperties;
import com.uniservice.visitors.dto.VisitorDtos.*;
import com.uniservice.visitors.entity.*;
import com.uniservice.visitors.repository.DeniedVisitorRepository;
import com.uniservice.visitors.repository.VisitEntryRepository;
import com.uniservice.visitors.repository.VisitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Visitors and guests. Staff register the people they expect and are their host; the reception and security desk
 * ({@code VISITOR_DESK}) checks them in and out, records walk-ins (the chosen host confirms before entry), prints
 * badges and keeps the denied-entry list. Visitor data is kept for {@code app.visitors.retention-months}.
 */
@Service
@RequiredArgsConstructor
public class VisitorService {

    public static final String DESK = "VISITOR_DESK";
    static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 4;
    static final int SEARCH_LIMIT = 50;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);

    private final VisitRepository visits;
    private final VisitEntryRepository entries;
    private final DeniedVisitorRepository denied;
    private final UserRepository users;
    private final StaffProfileRepository staffProfiles;
    private final NotificationService notifications;
    private final BrandingService branding;
    private final VisitorProperties props;
    private final Clock clock;

    // ---- staff: my visitors ----

    @Transactional
    public VisitResponse register(VisitRequest req, User host) {
        LocalDate today = today();
        LocalDate end = req.endDate() == null ? req.visitDate() : req.endDate();
        if (req.visitDate().isBefore(today)) throw new IllegalArgumentException("The visit date cannot be in the past");
        if (end.isBefore(req.visitDate())) throw new IllegalArgumentException("The last day cannot be before the first day");
        if (req.visitDate().plusDays(props.getMaxRangeDays()).isBefore(end)) {
            throw new IllegalArgumentException("One registration can cover at most " + props.getMaxRangeDays() + " days");
        }
        Visit v = visits.save(Visit.builder()
                .visitCode(newCode())
                .visitorName(req.visitorName().trim())
                .visitorPhone(blankToNull(req.visitorPhone()))
                .organisation(blankToNull(req.organisation()))
                .purpose(req.purpose().trim())
                .host(host)
                .hostName(displayName(host))
                .building(req.building().trim())
                .office(blankToNull(req.office()))
                .visitDate(req.visitDate())
                .endDate(end)
                .expectedTime(req.expectedTime())
                .vehiclePlate(plate(req.vehiclePlate()))
                .walkIn(false)
                .status(VisitStatus.SCHEDULED)
                .registeredBy(displayName(host))
                .build());
        return toResponse(v, List.of(), false);
    }

    @Transactional(readOnly = true)
    public List<VisitResponse> mine(User host, boolean past) {
        LocalDate today = today();
        List<Visit> found = past
                ? visits.findTop100ByHostAndEndDateLessThanOrderByVisitDateDescIdDesc(host, today)
                : visits.findByHostAndEndDateGreaterThanEqualOrderByVisitDateAscIdAsc(host, today);
        return withEntries(found, false);
    }

    @Transactional
    public VisitResponse cancel(Long id, User user) {
        Visit v = hostVisit(id, user);
        if (v.getStatus() == VisitStatus.CANCELLED) throw new IllegalArgumentException("This visit is already cancelled");
        if (entries.findFirstByVisitAndCheckedOutAtIsNull(v).isPresent()) {
            throw new IllegalArgumentException("Your visitor is on site; the desk must check them out first");
        }
        v.setStatus(VisitStatus.CANCELLED);
        return toResponse(v, entries.findByVisitOrderByCheckedInAtAsc(v), false);
    }

    /** The host lets a walk-in in ({@code confirm}) or turns them away. */
    @Transactional
    public VisitResponse decideWalkIn(Long id, boolean confirm, User user) {
        Visit v = hostVisit(id, user);
        if (v.getStatus() != VisitStatus.AWAITING_HOST) throw new IllegalArgumentException("This visitor is not waiting for you to confirm");
        v.setStatus(confirm ? VisitStatus.SCHEDULED : VisitStatus.HOST_DECLINED);
        v.setHostDecidedAt(clock.instant());
        return toResponse(v, List.of(), false);
    }

    /** A QR code of the visit code, for the host to share with their visitor. */
    @Transactional(readOnly = true)
    public byte[] qrPng(Long id, User user) {
        return VisitorBadgePdf.qrPng(hostVisit(id, user).getVisitCode());
    }

    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        for (Visit v : visits.findByHostAndStatus(user, VisitStatus.AWAITING_HOST)) {
            out.add(PendingAction.item("Visitors", "Confirm your visitor: " + v.getVisitorName(),
                    "Waiting at reception, " + v.getBuilding() + ". Let them in or turn them away.", "/my-visitors",
                    v.getVisitDate(), today));
        }
        if (authorities.contains(DESK)) {
            long over = entries.findOnSite().stream().filter(this::overstay).count();
            if (over > 0) out.add(PendingAction.queue("Visitors", "Visitors still on site after closing time", "/visitor-desk", over));
        }
        return out;
    }

    // ---- desk ----

    @Transactional(readOnly = true)
    public List<VisitResponse> expectedToday() {
        List<Visit> found = new ArrayList<>(visits.findCovering(today()));
        found.sort(Comparator.comparing((Visit v) -> v.getExpectedTime() == null ? LocalTime.MAX : v.getExpectedTime())
                .thenComparing(Visit::getVisitorName, String.CASE_INSENSITIVE_ORDER));
        return withEntries(found, true);
    }

    @Transactional(readOnly = true)
    public List<VisitResponse> search(String query) {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) throw new IllegalArgumentException("Type at least 2 characters to search");
        String code = normaliseCode(q);
        String digits = q.replaceAll("\\D", "");
        if (digits.length() < 4) digits = "";
        String name = "%" + q.toLowerCase(Locale.ROOT).replace("%", "").replace("_", "") + "%";
        return withEntries(visits.search(code, name, digits, "%" + digits + "%", PageRequest.of(0, SEARCH_LIMIT)), true);
    }

    @Transactional(readOnly = true)
    public List<OnSiteResponse> onSite() {
        return entries.findOnSite().stream()
                .map(e -> new OnSiteResponse(toResponse(e.getVisit(), List.of(e), true), toEntry(e)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<HostOption> hosts(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.length() < 2) return List.of();
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(s -> s.getUser() != null && s.getUser().isEnabled())
                .filter(s -> displayName(s.getUser()).toLowerCase(Locale.ROOT).contains(q)
                        || (s.getStaffNumber() != null && s.getStaffNumber().toLowerCase(Locale.ROOT).contains(q)))
                .map(s -> new HostOption(s.getUser().getId(), displayName(s.getUser()),
                        s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), s.getDesignation()))
                .sorted(Comparator.comparing(HostOption::name, String.CASE_INSENSITIVE_ORDER))
                .limit(20)
                .toList();
    }

    @Transactional
    public VisitResponse walkIn(WalkInRequest req, User desk) {
        User host = users.findById(req.hostUserId()).filter(User::isEnabled)
                .orElseThrow(() -> new NoSuchElementException("Host not found"));
        LocalDate today = today();
        Visit v = visits.save(Visit.builder()
                .visitCode(newCode())
                .visitorName(req.visitorName().trim())
                .visitorPhone(blankToNull(req.visitorPhone()))
                .organisation(blankToNull(req.organisation()))
                .purpose(req.purpose().trim())
                .host(host)
                .hostName(displayName(host))
                .building(req.building().trim())
                .office(blankToNull(req.office()))
                .visitDate(today)
                .endDate(today)
                .expectedTime(LocalTime.now(clock).withSecond(0).withNano(0))
                .vehiclePlate(plate(req.vehiclePlate()))
                .walkIn(true)
                .status(VisitStatus.AWAITING_HOST)
                .registeredBy(displayName(desk))
                .build());
        notifications.notify(host, v.getVisitorName() + (v.getOrganisation() == null ? "" : " (" + v.getOrganisation() + ")")
                + " is at reception, " + v.getBuilding() + ", to see you. Please confirm whether to let them in.", "/my-visitors");
        return toResponse(v, List.of(), true);
    }

    @Transactional
    public VisitResponse checkIn(Long visitId, CheckInRequest req, MultipartFile photo, User desk) {
        Visit v = findVisit(visitId);
        LocalDate today = today();
        switch (v.getStatus()) {
            case AWAITING_HOST -> throw new IllegalArgumentException("Waiting for " + v.getHostName() + " to confirm this visitor");
            case HOST_DECLINED -> throw new IllegalArgumentException(v.getHostName() + " declined this visitor");
            case CANCELLED -> throw new IllegalArgumentException("This visit was cancelled by the host");
            default -> { }
        }
        if (!v.covers(today)) {
            throw new IllegalArgumentException("This visit is booked for " + DAY.format(v.getVisitDate())
                    + (v.getEndDate().equals(v.getVisitDate()) ? "" : " to " + DAY.format(v.getEndDate())) + ", not today");
        }
        if (entries.findFirstByVisitAndCheckedOutAtIsNull(v).isPresent()) {
            throw new IllegalArgumentException(v.getVisitorName() + " is already checked in");
        }
        List<DeniedMatch> matches = deniedMatches(v.getVisitorName(), v.getVisitorPhone());
        String override = blankToNull(req.overrideReason());
        if (!matches.isEmpty() && (!req.overrideDenied() || override == null)) {
            DeniedMatch m = matches.get(0);
            throw new IllegalArgumentException("Warning: " + v.getVisitorName() + " matches the denied-entry list ("
                    + m.fullName() + ": " + m.reason() + "). Do not admit them unless security has cleared it, and give the reason.");
        }
        byte[] picture = photo == null || photo.isEmpty() ? null : PassportPhoto.normalise(bytes(photo));
        String badge = blankToNull(req.badgeNumber());
        if (badge == null) badge = v.getVisitCode() + "-" + (entries.countByVisit(v) + 1);
        Instant now = clock.instant();
        VisitEntry e = entries.save(VisitEntry.builder()
                .visit(v)
                .checkedInAt(now)
                .idType(req.idType())
                .badgeNumber(badge.toUpperCase(Locale.ROOT))
                .photo(picture)
                .checkedInBy(displayName(desk))
                .deniedOverrideReason(matches.isEmpty() ? null : override)
                .build());
        notifications.notify(v.getHost(), "Your visitor " + v.getVisitorName() + " has arrived at reception, "
                + v.getBuilding() + " (" + TIME.format(now.atZone(clock.getZone())) + ").", "/my-visitors");
        List<VisitEntry> all = new ArrayList<>(entries.findByVisitOrderByCheckedInAtAsc(v));
        if (all.stream().noneMatch(x -> x == e)) all.add(e);
        return toResponse(v, all, true);
    }

    @Transactional
    public VisitResponse checkOut(Long entryId, User desk) {
        VisitEntry e = findEntry(entryId);
        if (!e.onSite()) throw new IllegalArgumentException(e.getVisit().getVisitorName() + " has already been checked out");
        e.setCheckedOutAt(clock.instant());
        e.setCheckedOutBy(displayName(desk));
        return toResponse(e.getVisit(), entries.findByVisitOrderByCheckedInAtAsc(e.getVisit()), true);
    }

    /** The photo taken at check-in: only the desk and the visitor's host may see it. */
    @Transactional(readOnly = true)
    public byte[] entryPhoto(Long entryId, User user, boolean desk) {
        VisitEntry e = findEntry(entryId);
        if (!desk && !e.getVisit().getHost().getId().equals(user.getId())) {
            throw new AccessDeniedException("Only the desk and the host can see this photo");
        }
        if (!e.hasPhoto()) throw new NoSuchElementException("No photo was taken");
        return e.getPhoto();
    }

    @Transactional(readOnly = true)
    public NamedFile badge(Long entryId) {
        VisitEntry e = findEntry(entryId);
        byte[] logo = null;
        try {
            var l = branding.logo();
            if ("image/png".equals(l.contentType()) || "image/jpeg".equals(l.contentType())) logo = l.bytes();
        } catch (NoSuchElementException ignored) {
            // no logo uploaded
        }
        LocalDate day = e.getCheckedInAt().atZone(clock.getZone()).toLocalDate();
        byte[] pdf = VisitorBadgePdf.render(e.getVisit(), e, day, branding.branding(), logo);
        return new NamedFile("visitor-badge-" + e.getBadgeNumber().replaceAll("[^A-Za-z0-9]+", "-") + ".pdf", pdf);
    }

    public record NamedFile(String fileName, byte[] bytes) {}

    @Transactional(readOnly = true)
    public Report report(LocalDate from, LocalDate to) {
        List<VisitEntry> found = entriesBetween(from, to);
        Map<LocalDate, Long> byDay = new TreeMap<>();
        Map<String, Long> byBuilding = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        long overstays = 0;
        for (VisitEntry e : found) {
            byDay.merge(e.getCheckedInAt().atZone(clock.getZone()).toLocalDate(), 1L, Long::sum);
            byBuilding.merge(e.getVisit().getBuilding(), 1L, Long::sum);
            if (overstay(e)) overstays++;
        }
        return new Report(from, to, found.size(), overstays,
                byDay.entrySet().stream().map(x -> new DayCount(x.getKey(), x.getValue())).toList(),
                byBuilding.entrySet().stream().map(x -> new BuildingCount(x.getKey(), x.getValue()))
                        .sorted(Comparator.comparing(BuildingCount::visits).reversed()).toList(),
                found.stream().map(e -> new OnSiteResponse(toResponse(e.getVisit(), List.of(e), true), toEntry(e))).toList());
    }

    @Transactional(readOnly = true)
    public byte[] csv(LocalDate from, LocalDate to) {
        StringBuilder sb = new StringBuilder("Date,Visit code,Visitor,Phone,Organisation,Purpose,Host,Building,Office,"
                + "Vehicle,Walk-in,Checked in,Checked out,ID shown,Badge,Overstay\r\n");
        ZoneId zone = clock.getZone();
        for (VisitEntry e : entriesBetween(from, to)) {
            Visit v = e.getVisit();
            ZonedDateTime in = e.getCheckedInAt().atZone(zone);
            row(sb, in.toLocalDate().toString(), v.getVisitCode(), v.getVisitorName(), v.getVisitorPhone(), v.getOrganisation(),
                    v.getPurpose(), v.getHostName(), v.getBuilding(), v.getOffice(), v.getVehiclePlate(), v.isWalkIn() ? "Yes" : "No",
                    TIME.format(in), e.getCheckedOutAt() == null ? "" : e.getCheckedOutAt().atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                    e.getIdType().name(), e.getBadgeNumber(), overstay(e) ? "Yes" : "No");
        }
        return ("\uFEFF" + sb).getBytes(StandardCharsets.UTF_8);
    }

    public DeskSettings settings() {
        return new DeskSettings(TIME.format(props.getClosingTime()), props.getRetentionMonths());
    }

    // ---- denied-entry list ----

    @Transactional(readOnly = true)
    public List<DeniedResponse> deniedList(boolean includeRemoved) {
        List<DeniedVisitor> found = includeRemoved ? denied.findTop200ByOrderByCreatedAtDesc() : denied.findByActiveTrueOrderByFullNameAsc();
        return found.stream().map(VisitorService::toDenied).toList();
    }

    @Transactional
    public DeniedResponse addDenied(DeniedRequest req, User desk) {
        return toDenied(denied.save(DeniedVisitor.builder()
                .fullName(req.fullName().trim())
                .phone(blankToNull(req.phone()))
                .reason(req.reason().trim())
                .active(true)
                .addedBy(displayName(desk))
                .build()));
    }

    @Transactional
    public DeniedResponse removeDenied(Long id, User desk) {
        DeniedVisitor d = denied.findById(id).orElseThrow(() -> new NoSuchElementException("Entry not found"));
        if (!d.isActive()) throw new IllegalArgumentException("This person is no longer on the list");
        d.setActive(false);
        d.setRemovedBy(displayName(desk));
        d.setRemovedAt(clock.instant());
        return toDenied(d);
    }

    /** Active denied-list entries that match a visitor by name (ignoring case, spaces and punctuation) or phone. */
    List<DeniedMatch> deniedMatches(String name, String phone) {
        String n = normaliseName(name);
        String p = phoneKey(phone);
        List<DeniedMatch> out = new ArrayList<>();
        for (DeniedVisitor d : denied.findByActiveTrueOrderByFullNameAsc()) {
            boolean byName = !n.isEmpty() && n.equals(normaliseName(d.getFullName()));
            String dp = phoneKey(d.getPhone());
            boolean byPhone = !p.isEmpty() && p.equals(dp);
            if (byName || byPhone) out.add(new DeniedMatch(d.getId(), d.getFullName(), d.getReason()));
        }
        return out;
    }

    // ---- retention ----

    /** Deletes visits (with their entries and photos) whose last day is older than the retention period. */
    @Transactional
    public int purgeExpired() {
        LocalDate cutoff = today().minusMonths(Math.max(1, props.getRetentionMonths()));
        entries.deleteForVisitsEndedBefore(cutoff);
        return visits.deleteEndedBefore(cutoff);
    }

    // ---- helpers ----

    boolean overstay(VisitEntry e) {
        ZoneId zone = clock.getZone();
        Instant closing = e.getCheckedInAt().atZone(zone).toLocalDate().atTime(props.getClosingTime()).atZone(zone).toInstant();
        if (!e.getCheckedInAt().isBefore(closing)) {
            // Arrived after closing time (an evening event): overstaying once the next day starts.
            closing = e.getCheckedInAt().atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant();
        }
        Instant end = e.getCheckedOutAt() == null ? clock.instant() : e.getCheckedOutAt();
        return end.isAfter(closing);
    }

    private List<VisitEntry> entriesBetween(LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new IllegalArgumentException("Choose a date range");
        if (to.isBefore(from)) throw new IllegalArgumentException("The end date cannot be before the start date");
        if (from.plusDays(366).isBefore(to)) throw new IllegalArgumentException("Choose a range of at most a year");
        ZoneId zone = clock.getZone();
        return entries.findCheckedInBetween(from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant());
    }

    private List<VisitResponse> withEntries(List<Visit> found, boolean desk) {
        if (found.isEmpty()) return List.of();
        Map<Long, List<VisitEntry>> byVisit = entries.findByVisitInOrderByCheckedInAtAsc(found).stream()
                .collect(Collectors.groupingBy(e -> e.getVisit().getId()));
        return found.stream().map(v -> toResponse(v, byVisit.getOrDefault(v.getId(), List.of()), desk)).toList();
    }

    String newCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder("V-");
            for (int i = 0; i < CODE_LENGTH; i++) sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            if (!visits.existsByVisitCode(sb.toString())) return sb.toString();
        }
        throw new IllegalStateException("Could not create a unique visit code");
    }

    /** "v7k3q", "V-7K3Q" and "V 7k3q" all become "V-7K3Q". */
    static String normaliseCode(String raw) {
        String s = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (s.startsWith("V") && s.length() == CODE_LENGTH + 1) s = s.substring(1);
        return s.length() == CODE_LENGTH ? "V-" + s : "";
    }

    static String normaliseName(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ").trim()
                .replaceAll("\\s+", " ");
    }

    /** The last ten digits, so "+234 803 123 4567" and "0803 123 4567" match. */
    static String phoneKey(String phone) {
        if (phone == null) return "";
        String d = phone.replaceAll("\\D", "");
        if (d.length() < 7) return "";
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private String stage(Visit v, List<VisitEntry> es) {
        if (v.getStatus() != VisitStatus.SCHEDULED) return v.getStatus().name();
        if (es.stream().anyMatch(VisitEntry::onSite)) return "ON_SITE";
        LocalDate today = today();
        ZoneId zone = clock.getZone();
        boolean cameToday = es.stream().anyMatch(e -> e.getCheckedInAt().atZone(zone).toLocalDate().equals(today));
        if (cameToday) return "LEFT";
        if (v.covers(today)) return "EXPECTED";
        return v.getVisitDate().isAfter(today) ? "UPCOMING" : (es.isEmpty() ? "NO_SHOW" : "VISITED");
    }

    private VisitResponse toResponse(Visit v, List<VisitEntry> es, boolean desk) {
        return new VisitResponse(v.getId(), v.getVisitCode(), v.getVisitorName(), v.getVisitorPhone(), v.getOrganisation(),
                v.getPurpose(), v.getHost().getId(), v.getHostName(), v.getBuilding(), v.getOffice(), v.getVisitDate(),
                v.getEndDate(), v.getExpectedTime(), v.getVehiclePlate(), v.isWalkIn(), v.getStatus(), v.getRegisteredBy(),
                v.getCreatedAt(), stage(v, es), es.stream().map(this::toEntry).toList(),
                desk ? deniedMatches(v.getVisitorName(), v.getVisitorPhone()) : List.of());
    }

    private EntryResponse toEntry(VisitEntry e) {
        return new EntryResponse(e.getId(), e.getCheckedInAt(), e.getCheckedOutAt(), e.getIdType(), e.getBadgeNumber(),
                e.hasPhoto(), e.getCheckedInBy(), e.getCheckedOutBy(), e.getDeniedOverrideReason(), overstay(e));
    }

    private static DeniedResponse toDenied(DeniedVisitor d) {
        return new DeniedResponse(d.getId(), d.getFullName(), d.getPhone(), d.getReason(), d.isActive(), d.getAddedBy(),
                d.getCreatedAt(), d.getRemovedBy(), d.getRemovedAt());
    }

    private static void row(StringBuilder sb, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            String c = cells[i] == null ? "" : cells[i];
            if (!c.isEmpty() && "=+-@\t\r".indexOf(c.charAt(0)) >= 0) c = "'" + c; // stop spreadsheet formulas
            if (c.contains(",") || c.contains("\"") || c.contains("\n") || c.contains("\r")) c = "\"" + c.replace("\"", "\"\"") + "\"";
            sb.append(c);
        }
        sb.append("\r\n");
    }

    private Visit hostVisit(Long id, User user) {
        Visit v = findVisit(id);
        if (!v.getHost().getId().equals(user.getId())) throw new AccessDeniedException("This visitor is not yours");
        return v;
    }

    private Visit findVisit(Long id) {
        return visits.findById(id).orElseThrow(() -> new NoSuchElementException("Visit not found"));
    }

    private VisitEntry findEntry(Long id) {
        return entries.findById(id).orElseThrow(() -> new NoSuchElementException("Visit entry not found"));
    }

    private static byte[] bytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("The photo could not be read.");
        }
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String plate(String s) {
        String p = blankToNull(s);
        return p == null ? null : p.toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private LocalDate today() { return LocalDate.now(clock); }
}
