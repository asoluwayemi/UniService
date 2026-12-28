package com.uniservice.research.service;

import com.uniservice.academic.entity.AcademicPublication;
import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.promotion.entity.PromotionApplication;
import com.uniservice.promotion.repository.PromotionApplicationRepository;
import com.uniservice.research.dto.ResearchDtos.*;
import com.uniservice.research.entity.PublicationAuthor;
import com.uniservice.research.repository.PublicationAuthorRepository;
import com.uniservice.research.repository.ResearchPublicationRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Publications on top of the academic package's records: the full reference with ordered authors, BibTeX and RIS
 * import with a preview, co-authors who are staff seeing the entry on their own list, the research office's
 * verification, and verified output for promotion and the staff profile.
 */
@Service
@RequiredArgsConstructor
public class PublicationService {

    public static final Set<String> CATEGORIES = Set.of("JOURNAL", "BOOK", "BOOK_CHAPTER", "CONFERENCE", "PATENT", "OTHER");
    static final String MY_RESEARCH = "/my-research";

    private final ResearchPublicationRepository publications;
    private final PublicationAuthorRepository authors;
    private final StaffProfileRepository staffProfiles;
    private final PromotionApplicationRepository promotions;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- my publications ----

    /** What the staff member recorded and what colleagues recorded with them as a linked co-author. */
    @Transactional(readOnly = true)
    public List<PublicationView> mine(User user) {
        StaffProfile me = profileFor(user);
        return views(visibleTo(me), me);
    }

    @Transactional
    public PublicationView create(User user, PublicationInput in) {
        StaffProfile me = profileFor(user);
        AcademicPublication p = AcademicPublication.builder().staffProfile(me).impactFactor(BigDecimal.ZERO).build();
        apply(p, in);
        p = publications.save(p);
        saveAuthors(p, in.authors(), me);
        return views(List.of(p), me).get(0);
    }

    /** Only the staff member who recorded it may change it; a change clears the research office's verification. */
    @Transactional
    public PublicationView update(Long id, User user, PublicationInput in) {
        StaffProfile me = profileFor(user);
        AcademicPublication p = owned(id, me);
        apply(p, in);
        p.setVerifiedAt(null);
        p.setVerifiedByName(null);
        publications.save(p);
        authors.deleteByPublication(p);
        authors.flush();
        saveAuthors(p, in.authors(), me);
        return views(List.of(p), me).get(0);
    }

    @Transactional
    public void delete(Long id, User user) {
        StaffProfile me = profileFor(user);
        AcademicPublication p = owned(id, me);
        authors.deleteByPublication(p);
        publications.delete(p);
    }

    /** Whether this verified publication shows on the caller's profile: their own record, or their co-author link. */
    @Transactional
    public PublicationView setShowOnProfile(Long id, User user, boolean show) {
        StaffProfile me = profileFor(user);
        AcademicPublication p = find(id);
        if (same(p.getStaffProfile(), me)) {
            p.setShowOnProfile(show);
            publications.save(p);
        } else {
            List<PublicationAuthor> mine = authors.findByPublicationOrderByPositionAsc(p).stream()
                    .filter(a -> same(a.getStaffProfile(), me)).toList();
            if (mine.isEmpty()) throw new AccessDeniedException("You are not an author of this publication");
            mine.forEach(a -> a.setShowOnProfile(show));
            authors.saveAll(mine);
        }
        return views(List.of(p), me).get(0);
    }

    // ---- import ----

    @Transactional(readOnly = true)
    public ImportPreview previewImport(User user, byte[] bytes, String fileName) {
        StaffProfile me = profileFor(user);
        String format = fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".ris") ? "RIS"
                : fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".bib") ? "BibTeX"
                : BibliographyParser.looksLikeRis(new String(bytes == null ? new byte[0] : bytes)) ? "RIS" : "BibTeX";
        List<BibliographyParser.Entry> entries = BibliographyParser.parse(bytes, fileName);
        List<StaffProfile> staff = activeStaff();
        Duplicates dup = new Duplicates(visibleTo(me));
        List<ImportRow> rows = new ArrayList<>();
        int duplicates = 0;
        for (int i = 0; i < entries.size(); i++) {
            BibliographyParser.Entry e = entries.get(i);
            List<AuthorInput> authorInputs = e.authors().stream()
                    .map(name -> new AuthorInput(name, matchStaff(name, me, staff))).toList();
            PublicationInput in = new PublicationInput(e.category(), e.title(), e.year(), authorInputs, e.venue(), e.volume(),
                    e.issue(), e.pages(), e.doi(), e.url(), null, false, false, null);
            String reason = dup.check(in);
            if (reason != null) duplicates++;
            rows.add(new ImportRow(i, in, reason != null, reason, e.problems()));
        }
        return new ImportPreview(format, rows, duplicates);
    }

    /** Saves the previewed entries the staff member kept, skipping any that are already on their list. */
    @Transactional
    public ImportResult saveImport(User user, List<PublicationInput> items) {
        StaffProfile me = profileFor(user);
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Choose at least one publication to import");
        Duplicates dup = new Duplicates(visibleTo(me));
        int saved = 0;
        List<String> skipped = new ArrayList<>();
        for (PublicationInput in : items) {
            if (in.year() == null || in.title() == null || in.title().isBlank()) {
                skipped.add(in.title() == null ? "(untitled)" : in.title());
                continue;
            }
            if (dup.check(in) != null) { skipped.add(in.title()); continue; }
            AcademicPublication p = AcademicPublication.builder().staffProfile(me).impactFactor(BigDecimal.ZERO).build();
            apply(p, in);
            p = publications.save(p);
            saveAuthors(p, in.authors(), me);
            saved++;
        }
        return new ImportResult(saved, skipped.size(), skipped);
    }

    // ---- research office ----

    @Transactional(readOnly = true)
    public List<PublicationView> all(Boolean verified) {
        List<AcademicPublication> list = publications.findAll().stream()
                .filter(p -> verified == null || p.isVerified() == verified).toList();
        return views(list, null);
    }

    @Transactional
    public PublicationView verify(Long id, boolean verified, User officer) {
        AcademicPublication p = find(id);
        if (verified) {
            p.setVerifiedAt(clock.instant());
            p.setVerifiedByName(officer.getFirstName() + " " + officer.getLastName());
        } else {
            p.setVerifiedAt(null);
            p.setVerifiedByName(null);
        }
        publications.save(p);
        if (verified && p.getStaffProfile().getUser() != null) {
            notifications.notify(p.getStaffProfile().getUser(), "The research office verified your publication \"" + p.getTitle() + "\"", MY_RESEARCH);
        }
        return views(List.of(p), null).get(0);
    }

    @Transactional(readOnly = true)
    public long countAwaitingVerification() {
        return publications.countByVerifiedAtIsNull();
    }

    @Transactional(readOnly = true)
    public PublicationStats stats() {
        List<AcademicPublication> list = publications.findAll();
        Map<Long, List<PublicationAuthor>> byPub = authorsByPublication(list);
        int indexed = (int) list.stream().filter(PublicationService::indexed).count();
        int verified = (int) list.stream().filter(AcademicPublication::isVerified).count();

        // Per department: each publication once per department that has an author on it.
        Map<String, int[]> dept = new TreeMap<>();
        // Per staff member: each staff author (the one who recorded it and linked co-authors) once.
        Map<String, int[]> staff = new TreeMap<>();
        Map<String, StaffProfile> staffKeys = new HashMap<>();
        for (AcademicPublication p : list) {
            int year = p.getYearPublished();
            Set<StaffProfile> people = new LinkedHashSet<>();
            people.add(p.getStaffProfile());
            byPub.getOrDefault(p.getId(), List.of()).stream().map(PublicationAuthor::getStaffProfile).filter(Objects::nonNull).forEach(people::add);
            Map<Long, StaffProfile> unique = new LinkedHashMap<>();
            people.forEach(s -> unique.putIfAbsent(s.getId(), s));
            Set<String> depts = new LinkedHashSet<>();
            for (StaffProfile s : unique.values()) {
                depts.add(department(s));
                String key = s.getId() + "|" + year;
                staffKeys.put(key, s);
                bump(staff, key, indexed(p));
            }
            for (String d : depts) bump(dept, d + "|" + year, indexed(p));
        }
        List<StatRow> deptRows = dept.entrySet().stream().map(e -> {
            String[] k = e.getKey().split("\\|");
            return new StatRow(k[0], null, null, Integer.parseInt(k[1]), e.getValue()[0], e.getValue()[1]);
        }).sorted(Comparator.comparing(StatRow::department).thenComparing(StatRow::year, Comparator.reverseOrder())).toList();
        List<StatRow> staffRows = staff.entrySet().stream().map(e -> {
            StaffProfile s = staffKeys.get(e.getKey());
            int year = Integer.parseInt(e.getKey().split("\\|")[1]);
            return new StatRow(department(s), s.getId(), name(s), year, e.getValue()[0], e.getValue()[1]);
        }).sorted(Comparator.comparing(StatRow::staffName).thenComparing(StatRow::year, Comparator.reverseOrder())).toList();
        List<Integer> years = list.stream().map(AcademicPublication::getYearPublished).distinct().sorted(Comparator.reverseOrder()).toList();
        double share = list.isEmpty() ? 0 : Math.round(1000.0 * indexed / list.size()) / 10.0;
        return new PublicationStats(list.size(), verified, indexed, share, years, deptRows, staffRows);
    }

    @Transactional(readOnly = true)
    public String csv() {
        List<List<?>> rows = new ArrayList<>();
        rows.add(List.of("Title", "Type", "Year", "Authors", "Journal / publisher", "Volume", "Issue", "Pages", "DOI", "URL",
                "Scopus", "Web of Science", "Other index", "Verified", "Recorded by", "Department"));
        for (PublicationView v : all(null)) {
            rows.add(Arrays.asList(v.title(), v.category(), v.year(),
                    v.authors().stream().map(AuthorView::name).collect(Collectors.joining("; ")), v.venue(), v.volume(), v.issue(),
                    v.pages(), v.doi(), v.url(), v.indexedScopus() ? "Yes" : "No", v.indexedWos() ? "Yes" : "No", v.indexedOther(),
                    v.verified() ? "Yes" : "No", v.ownerName(), v.department()));
        }
        return ResearchCsv.write(rows);
    }

    // ---- promotion and profile ----

    /**
     * Verified publications of the applicant (their own and those they co-authored) from the year of their last
     * promotion before this application; with no earlier promotion, from their appointment to the present post or hire.
     */
    @Transactional(readOnly = true)
    public PromotionOutput promotionOutput(Long applicationId, User caller, boolean canManage) {
        PromotionApplication app = promotions.findById(applicationId)
                .orElseThrow(() -> new NoSuchElementException("Promotion application not found"));
        StaffProfile staff = app.getStaffProfile();
        if (!canManage && (staff.getUser() == null || !staff.getUser().getId().equals(caller.getId()))) {
            throw new AccessDeniedException("You do not have access to this promotion application");
        }
        LocalDate applied = app.getCreatedAt() == null ? LocalDate.now(clock) : app.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate since = sinceLastPromotion(staff, applied);
        List<AcademicPublication> list = visibleTo(staff).stream()
                .filter(AcademicPublication::isVerified)
                .filter(p -> since == null || p.getYearPublished() >= since.getYear())
                .toList();
        List<PublicationView> views = views(list, null);
        return new PromotionOutput(since, views.size(), (int) list.stream().filter(PublicationService::indexed).count(), views);
    }

    static LocalDate sinceLastPromotion(StaffProfile s, LocalDate applied) {
        for (LocalDate d : Arrays.asList(s.getLastPromotionDate(), s.getDateAppointedToPresentPost(), s.getDateOfHire())) {
            if (d != null && d.isBefore(applied)) return d;
        }
        return null;
    }

    /** Verified publications the staff member chose to show on their profile. */
    @Transactional(readOnly = true)
    public List<PublicationView> onProfile(Long staffProfileId) {
        StaffProfile staff = staffProfiles.findById(staffProfileId).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        Set<Long> shownLinks = authors.findPublicationsLinkedTo(staff).stream()
                .flatMap(p -> authors.findByPublicationOrderByPositionAsc(p).stream())
                .filter(a -> same(a.getStaffProfile(), staff) && a.isShowOnProfile())
                .map(a -> a.getPublication().getId()).collect(Collectors.toSet());
        List<AcademicPublication> list = visibleTo(staff).stream()
                .filter(AcademicPublication::isVerified)
                .filter(p -> same(p.getStaffProfile(), staff) ? p.isShowOnProfile() : shownLinks.contains(p.getId()))
                .toList();
        return views(list, null);
    }

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        return activeStaff().stream()
                .map(s -> new StaffOption(s.getId(), name(s), s.getStaffNumber(), department(s)))
                .sorted(Comparator.comparing(StaffOption::name)).toList();
    }

    // ---- helpers ----

    List<AcademicPublication> visibleTo(StaffProfile staff) {
        Map<Long, AcademicPublication> out = new LinkedHashMap<>();
        publications.findByStaffProfile(staff).forEach(p -> out.put(p.getId(), p));
        authors.findPublicationsLinkedTo(staff).forEach(p -> out.putIfAbsent(p.getId(), p));
        return out.values().stream()
                .sorted(Comparator.comparing(AcademicPublication::getYearPublished, Comparator.reverseOrder())
                        .thenComparing(AcademicPublication::getId, Comparator.reverseOrder()))
                .toList();
    }

    private void apply(AcademicPublication p, PublicationInput in) {
        String category = in.category() == null ? "" : in.category().trim().toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(category)) throw new IllegalArgumentException("Unknown publication type: " + in.category());
        if (in.title() == null || in.title().isBlank()) throw new IllegalArgumentException("The title is required");
        int thisYear = LocalDate.now(clock).getYear();
        if (in.year() == null || in.year() < 1900 || in.year() > thisYear + 1) {
            throw new IllegalArgumentException("Enter a year between 1900 and " + (thisYear + 1));
        }
        p.setCategory(category);
        p.setTitle(limit(in.title().strip(), 500));
        p.setYearPublished(in.year());
        p.setJournalPublisher(limit(blank(in.venue()), 200));
        p.setVolume(limit(blank(in.volume()), 50));
        p.setIssue(limit(blank(in.issue()), 50));
        p.setPages(limit(blank(in.pages()), 50));
        p.setDoiIsbn(limit(BibliographyParser.doi(in.doi()), 100));
        p.setUrl(limit(blank(in.url()), 500));
        p.setDocumentUrl(limit(blank(in.documentUrl()), 500));
        p.setIndexedScopus(in.indexedScopus());
        p.setIndexedWos(in.indexedWos());
        p.setIndexedOther(limit(blank(in.indexedOther()), 100));
    }

    private void saveAuthors(AcademicPublication p, List<AuthorInput> list, StaffProfile owner) {
        if (list == null) return;
        List<PublicationAuthor> out = new ArrayList<>();
        Set<Long> linked = new HashSet<>();
        int pos = 1;
        for (AuthorInput a : list) {
            StaffProfile staff = null;
            if (a.staffProfileId() != null && linked.add(a.staffProfileId())) {
                staff = same(owner, a.staffProfileId()) ? owner : staffProfiles.findById(a.staffProfileId())
                        .orElseThrow(() -> new IllegalArgumentException("Staff member " + a.staffProfileId() + " was not found"));
            }
            String name = blank(a.name());
            if (name == null && staff != null) name = name(staff);
            if (name == null) continue;
            out.add(PublicationAuthor.builder().publication(p).position(pos++).name(limit(name, 200)).staffProfile(staff).build());
        }
        authors.saveAll(out);
    }

    private List<PublicationView> views(List<AcademicPublication> list, StaffProfile viewer) {
        Map<Long, List<PublicationAuthor>> byPub = authorsByPublication(list);
        return list.stream().map(p -> {
            List<PublicationAuthor> as = byPub.getOrDefault(p.getId(), List.of()).stream()
                    .sorted(Comparator.comparingInt(PublicationAuthor::getPosition)).toList();
            boolean mine = viewer != null && same(p.getStaffProfile(), viewer);
            boolean shown = viewer == null || mine ? p.isShowOnProfile()
                    : as.stream().anyMatch(a -> same(a.getStaffProfile(), viewer) && a.isShowOnProfile());
            return new PublicationView(p.getId(), p.getCategory(), p.getTitle(),
                    as.stream().map(a -> new AuthorView(a.getPosition(), a.getName(),
                            a.getStaffProfile() == null ? null : a.getStaffProfile().getId(),
                            a.getStaffProfile() == null ? null : name(a.getStaffProfile()))).toList(),
                    p.getJournalPublisher(), p.getYearPublished(), p.getVolume(), p.getIssue(), p.getPages(), p.getDoiIsbn(),
                    p.getUrl(), p.getDocumentUrl(), p.isIndexedScopus(), p.isIndexedWos(), p.getIndexedOther(),
                    p.isVerified(), p.getVerifiedAt(), p.getVerifiedByName(), shown,
                    p.getStaffProfile().getId(), name(p.getStaffProfile()), department(p.getStaffProfile()), mine);
        }).toList();
    }

    private Map<Long, List<PublicationAuthor>> authorsByPublication(List<AcademicPublication> list) {
        if (list.isEmpty()) return Map.of();
        return authors.findByPublicationIn(list).stream().collect(Collectors.groupingBy(a -> a.getPublication().getId()));
    }

    /** The one staff member the reference name fits, preferring the person importing; null if none or several. */
    static Long matchStaff(String authorName, StaffProfile me, List<StaffProfile> staff) {
        if (me.getUser() != null && AuthorNames.matches(authorName, me.getUser().getFirstName(), me.getUser().getLastName())) {
            return me.getId();
        }
        List<StaffProfile> hits = staff.stream()
                .filter(s -> s.getUser() != null && !s.getId().equals(me.getId()))
                .filter(s -> AuthorNames.matches(authorName, s.getUser().getFirstName(), s.getUser().getLastName()))
                .toList();
        return hits.size() == 1 ? hits.get(0).getId() : null;
    }

    /** Finds entries already on the list (same DOI, or same title and year), including earlier ones in the same batch. */
    static final class Duplicates {
        private final Set<String> dois = new HashSet<>();
        private final Set<String> titles = new HashSet<>();

        Duplicates(List<AcademicPublication> existing) {
            for (AcademicPublication p : existing) remember(p.getDoiIsbn(), p.getTitle(), p.getYearPublished());
        }

        /** Null if new (and remembers it), else why it is a duplicate. */
        String check(PublicationInput in) {
            String doi = doiKey(in.doi());
            String title = titleKey(in.title(), in.year());
            if (doi != null && dois.contains(doi)) return "Same DOI as a publication already on your list";
            if (title != null && titles.contains(title)) return "Same title and year as a publication already on your list";
            remember(in.doi(), in.title(), in.year());
            return null;
        }

        private void remember(String doi, String title, Integer year) {
            String d = doiKey(doi);
            if (d != null) dois.add(d);
            String t = titleKey(title, year);
            if (t != null) titles.add(t);
        }

        private static String doiKey(String doi) {
            String d = BibliographyParser.doi(doi);
            return d == null ? null : d.toLowerCase(Locale.ROOT);
        }

        private static String titleKey(String title, Integer year) {
            if (title == null || year == null) return null;
            String t = AuthorNames.normalise(title.replaceAll("[^\\p{L}\\p{N}]+", " ")).replace(" ", "");
            return t.isEmpty() ? null : t + "|" + year;
        }
    }

    private static boolean indexed(AcademicPublication p) {
        return p.isIndexedScopus() || p.isIndexedWos();
    }

    private static void bump(Map<String, int[]> m, String key, boolean indexed) {
        int[] c = m.computeIfAbsent(key, k -> new int[2]);
        c[0]++;
        if (indexed) c[1]++;
    }

    private AcademicPublication owned(Long id, StaffProfile me) {
        AcademicPublication p = find(id);
        if (!same(p.getStaffProfile(), me)) {
            throw new AccessDeniedException("Only the colleague who recorded this publication can change it");
        }
        return p;
    }

    private AcademicPublication find(Long id) {
        return publications.findById(id).orElseThrow(() -> new NoSuchElementException("Publication not found"));
    }

    private List<StaffProfile> activeStaff() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
    }

    StaffProfile profileFor(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("No staff profile exists for this account yet"));
    }

    static boolean same(StaffProfile a, StaffProfile b) {
        return a != null && b != null && Objects.equals(a.getId(), b.getId());
    }

    private static boolean same(StaffProfile a, Long id) {
        return a != null && Objects.equals(a.getId(), id);
    }

    static String name(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : s.getUser().getFirstName() + " " + s.getUser().getLastName();
    }

    static String department(StaffProfile s) {
        return s.getOrgUnit() == null ? "No department" : s.getOrgUnit().getName();
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String limit(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
