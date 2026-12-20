package com.uniservice.establishment.service;

import com.uniservice.auth.entity.User;
import com.uniservice.establishment.dto.EstablishmentDtos.*;
import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.establishment.repository.EstablishmentPostRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.recruitment.entity.ApplicationStatus;
import com.uniservice.recruitment.entity.JobVacancy;
import com.uniservice.recruitment.entity.VacancyStatus;
import com.uniservice.recruitment.repository.JobApplicationRepository;
import com.uniservice.recruitment.repository.JobVacancyRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The staff establishment: how many posts of each rank each unit is approved to have, how many are filled by
 * active staff, and how many are being recruited. Recruitment asks it whether a vacancy fits before publishing.
 */
@Service
@RequiredArgsConstructor
public class EstablishmentService {

    private final EstablishmentPostRepository posts;
    private final OrgUnitRepository orgUnits;
    private final StaffProfileRepository staffProfiles;
    private final JobVacancyRepository vacancies;
    private final JobApplicationRepository applications;

    // ---- reading ----

    @Transactional(readOnly = true)
    public Overview overview() {
        List<EstablishmentPost> all = posts.findAll();
        Map<String, List<StaffProfile>> staffByKey = activeStaffByKey();
        Map<Long, Integer> recruiting = inRecruitment(null);

        List<PostRow> rows = all.stream().map(p -> row(p, staffByKey, recruiting))
                .sorted(Comparator.comparing(PostRow::orgUnitName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(r -> r.gradeLevel() == null ? 0 : -r.gradeLevel())
                        .thenComparing(PostRow::designation, String.CASE_INSENSITIVE_ORDER))
                .toList();

        Set<String> postKeys = all.stream().map(EstablishmentService::key).collect(Collectors.toSet());
        Set<Long> unitsWithPosts = all.stream().map(p -> p.getOrgUnit().getId()).collect(Collectors.toSet());
        List<UnplacedStaff> unplaced = staffByKey.entrySet().stream()
                .filter(e -> !postKeys.contains(e.getKey()))
                .flatMap(e -> e.getValue().stream())
                .filter(s -> unitsWithPosts.contains(s.getOrgUnit().getId()))
                .map(s -> new UnplacedStaff(s.getId(), name(s), s.getStaffNumber(), s.getDesignation(),
                        s.getOrgUnit().getId(), s.getOrgUnit().getName()))
                .sorted(Comparator.comparing(UnplacedStaff::orgUnitName).thenComparing(UnplacedStaff::staffName))
                .toList();

        Map<Long, List<PostRow>> byUnit = rows.stream().collect(Collectors.groupingBy(PostRow::orgUnitId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, Long> unplacedByUnit = unplaced.stream().collect(Collectors.groupingBy(UnplacedStaff::orgUnitId, Collectors.counting()));
        List<UnitSummary> units = byUnit.values().stream().map(list -> new UnitSummary(
                list.get(0).orgUnitId(), list.get(0).orgUnitName(),
                sum(list, PostRow::approved), sum(list, PostRow::filled), sum(list, PostRow::inRecruitment), sum(list, PostRow::free),
                (int) list.stream().filter(r -> r.over() > 0).count(),
                unplacedByUnit.getOrDefault(list.get(0).orgUnitId(), 0L).intValue())).toList();

        Totals totals = new Totals(sum(rows, PostRow::approved), sum(rows, PostRow::filled), sum(rows, PostRow::inRecruitment),
                sum(rows, PostRow::free), (int) rows.stream().filter(r -> r.over() > 0).count(), unplaced.size());
        return new Overview(totals, units, rows, unplaced);
    }

    /** Posts in one unit (or all), for choosing the post a vacancy is raised against. */
    @Transactional(readOnly = true)
    public List<PostRow> list(Long orgUnitId) {
        return overview().posts().stream().filter(r -> orgUnitId == null || r.orgUnitId().equals(orgUnitId)).toList();
    }

    @Transactional(readOnly = true)
    public List<PostHolder> holders(Long postId) {
        EstablishmentPost post = find(postId);
        return activeStaffByKey().getOrDefault(key(post), List.of()).stream()
                .map(s -> new PostHolder(s.getId(), name(s), s.getStaffNumber(), s.getEmploymentType()))
                .sorted(Comparator.comparing(PostHolder::staffName)).toList();
    }

    /** Number of posts above the approved number, for the HR dashboard. */
    @Transactional(readOnly = true)
    public long postsOver() {
        return overview().totals().postsOver();
    }

    // ---- changing ----

    @Transactional
    public PostRow create(PostRequest request, User actor) {
        OrgUnit unit = activeUnit(request.orgUnitId());
        String designation = clean(request.designation());
        posts.findByOrgUnitAndDesignationIgnoreCase(unit, designation).ifPresent(p -> {
            throw new IllegalArgumentException(unit.getName() + " already has a post for " + p.getDesignation()
                    + ". Change its approved number instead.");
        });
        EstablishmentPost post = EstablishmentPost.builder().orgUnit(unit).category(request.category())
                .designation(designation).gradeLevel(request.gradeLevel()).approvedCount(request.approvedCount())
                .notes(blankToNull(request.notes())).build();
        post.setCreatedBy(actor.getUsername());
        post.setUpdatedBy(actor.getUsername());
        return rowFor(posts.save(post));
    }

    @Transactional
    public PostRow update(Long id, PostRequest request, User actor) {
        EstablishmentPost post = find(id);
        String designation = clean(request.designation());
        boolean identityChanged = !post.getOrgUnit().getId().equals(request.orgUnitId())
                || !post.getDesignation().equalsIgnoreCase(designation) || post.getCategory() != request.category();
        if (identityChanged) {
            if (vacancies.existsByEstablishmentPost(post)) {
                throw new IllegalArgumentException("Vacancies have been raised against this post, so its unit, rank and "
                        + "category can no longer change. Add a new post instead.");
            }
            OrgUnit unit = post.getOrgUnit().getId().equals(request.orgUnitId()) ? post.getOrgUnit() : activeUnit(request.orgUnitId());
            posts.findByOrgUnitAndDesignationIgnoreCase(unit, designation)
                    .filter(other -> !other.getId().equals(post.getId()))
                    .ifPresent(other -> {
                        throw new IllegalArgumentException(unit.getName() + " already has a post for " + other.getDesignation());
                    });
            post.setOrgUnit(unit);
            post.setDesignation(designation);
            post.setCategory(request.category());
        }
        post.setGradeLevel(request.gradeLevel());
        post.setApprovedCount(request.approvedCount());
        post.setNotes(blankToNull(request.notes()));
        post.setUpdatedBy(actor.getUsername());
        post.setUpdatedAt(Instant.now());
        return rowFor(posts.save(post));
    }

    @Transactional
    public void delete(Long id) {
        EstablishmentPost post = find(id);
        if (vacancies.existsByEstablishmentPost(post)) {
            throw new IllegalArgumentException("Vacancies have been raised against this post. Set its approved number to 0 instead.");
        }
        posts.delete(post);
    }

    // ---- checks used by recruitment ----

    @Transactional(readOnly = true)
    public EstablishmentPost post(Long id) {
        return find(id);
    }

    /** A vacancy raised against a post must be in the post's unit and staff category. */
    public void checkMatches(EstablishmentPost post, OrgUnit vacancyUnit, StaffCategory category) {
        if (vacancyUnit != null && !vacancyUnit.getId().equals(post.getOrgUnit().getId())) {
            throw new IllegalArgumentException("The approved post " + post.getDesignation() + " belongs to "
                    + post.getOrgUnit().getName() + ", not " + vacancyUnit.getName());
        }
        if (category != post.getCategory()) {
            throw new IllegalArgumentException("The approved post " + post.getDesignation() + " is for "
                    + label(post.getCategory()) + " staff");
        }
    }

    /**
     * Before a vacancy is opened (or its positions raised while open), its unfilled positions must fit in the posts
     * still free: approved, less active staff in the post, less other open vacancies for it.
     */
    @Transactional(readOnly = true)
    public void requireRoom(JobVacancy vacancy) {
        EstablishmentPost post = vacancy.getEstablishmentPost();
        if (post == null) return;
        int needed = Math.max(0, vacancy.getPositions() - hired(vacancy));
        int filled = activeStaffByKey().getOrDefault(key(post), List.of()).size();
        int others = inRecruitment(vacancy.getId()).getOrDefault(post.getId(), 0);
        int free = Math.max(0, post.getApprovedCount() - filled - others);
        if (needed > free) {
            throw new IllegalArgumentException("Only " + free + " of " + post.getApprovedCount() + " approved "
                    + post.getDesignation() + " posts in " + post.getOrgUnit().getName() + " are free (" + filled
                    + " filled, " + others + " in other open vacancies). Reduce the positions or get more posts approved.");
        }
    }

    /** Hiring into a post that is already full would put the unit over its establishment. */
    @Transactional(readOnly = true)
    public void requireVacantPost(EstablishmentPost post) {
        if (post == null) return;
        int filled = activeStaffByKey().getOrDefault(key(post), List.of()).size();
        if (filled >= post.getApprovedCount()) {
            throw new IllegalArgumentException("All " + post.getApprovedCount() + " approved " + post.getDesignation()
                    + " posts in " + post.getOrgUnit().getName() + " are filled. Get another post approved before hiring.");
        }
    }

    // ---- helpers ----

    private PostRow rowFor(EstablishmentPost p) {
        return row(p, activeStaffByKey(), inRecruitment(null));
    }

    private PostRow row(EstablishmentPost p, Map<String, List<StaffProfile>> staffByKey, Map<Long, Integer> recruiting) {
        int filled = staffByKey.getOrDefault(key(p), List.of()).size();
        int inRec = recruiting.getOrDefault(p.getId(), 0);
        int free = Math.max(0, p.getApprovedCount() - filled - inRec);
        int over = Math.max(0, filled - p.getApprovedCount());
        return new PostRow(p.getId(), p.getOrgUnit().getId(), p.getOrgUnit().getName(), p.getCategory(), p.getDesignation(),
                p.getGradeLevel(), p.getApprovedCount(), filled, inRec, free, over, p.getNotes());
    }

    private Map<String, List<StaffProfile>> activeStaffByKey() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(s -> s.getOrgUnit() != null && s.getDesignation() != null && !s.getDesignation().isBlank())
                .collect(Collectors.groupingBy(s -> key(s.getOrgUnit().getId(), s.getDesignation())));
    }

    /** Unfilled positions of open vacancies, per post, leaving out one vacancy if given. */
    private Map<Long, Integer> inRecruitment(Long exceptVacancyId) {
        Map<Long, Integer> out = new HashMap<>();
        for (JobVacancy v : vacancies.findByEstablishmentPostIsNotNullAndStatus(VacancyStatus.OPEN)) {
            if (v.getId().equals(exceptVacancyId)) continue;
            out.merge(v.getEstablishmentPost().getId(), Math.max(0, v.getPositions() - hired(v)), Integer::sum);
        }
        return out;
    }

    private int hired(JobVacancy v) {
        return v.getId() == null ? 0 : (int) applications.countByVacancyAndStatus(v, ApplicationStatus.HIRED);
    }

    private OrgUnit activeUnit(Long id) {
        OrgUnit unit = orgUnits.findById(id).orElseThrow(() -> new IllegalArgumentException("Organization unit not found"));
        if (unit.getStatus() != OrgUnitStatus.ACTIVE) {
            throw new IllegalArgumentException(unit.getName() + " is not an active unit");
        }
        return unit;
    }

    private EstablishmentPost find(Long id) {
        return posts.findById(id).orElseThrow(() -> new NoSuchElementException("Establishment post not found"));
    }

    private static String key(EstablishmentPost p) {
        return key(p.getOrgUnit().getId(), p.getDesignation());
    }

    static String key(Long unitId, String designation) {
        return unitId + "|" + designation.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String clean(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static int sum(List<PostRow> rows, java.util.function.ToIntFunction<PostRow> f) {
        return rows.stream().mapToInt(f).sum();
    }

    private static String label(StaffCategory c) {
        return c == StaffCategory.ACADEMIC ? "academic" : "non-academic";
    }

    private static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }
}
