package com.uniservice.succession.service;

import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.promotion.repository.PromotionApplicationRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.succession.dto.SuccessionDtos.*;
import com.uniservice.succession.repository.PoolMemberRepository;
import com.uniservice.succession.repository.SuccessorRepository;
import com.uniservice.training.entity.TrainingEnrollment;
import com.uniservice.training.repository.TrainingEnrollmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;

import static com.uniservice.succession.service.SuccessionNames.ref;

/**
 * One page on a (potential) successor, read from the records other modules keep: recent appraisals (grading and
 * promotability), training attended or booked, promotion applications, and the retirement date. Nothing is copied.
 */
@Service
@RequiredArgsConstructor
public class SuccessorSummaryService {

    static final int MAX_APPRAISALS = 5;
    static final int MAX_TRAINING = 10;

    private final StaffProfileRepository staffProfiles;
    private final AppraisalFormRepository appraisals;
    private final TrainingEnrollmentRepository enrollments;
    private final PromotionApplicationRepository promotions;
    private final SuccessorRepository successors;
    private final PoolMemberRepository poolMembers;
    private final SuccessionService succession;
    private final Clock clock;

    @Transactional(readOnly = true)
    public StaffSummary summary(Long staffProfileId) {
        StaffProfile s = staffProfiles.findById(staffProfileId).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        LocalDate today = LocalDate.now(clock);
        List<AppraisalLine> appraisalLines = appraisals.findByStaffProfileOrderByCreatedAtDesc(s).stream()
                .limit(MAX_APPRAISALS).map(SuccessorSummaryService::line).toList();
        List<TrainingLine> training = enrollments.findByStaffProfileOrderByCreatedAtDesc(s).stream()
                .limit(MAX_TRAINING).map(SuccessorSummaryService::line).toList();
        List<PromotionLine> promotionLines = promotions.findByStaffProfileOrderByCreatedAtDesc(s).stream()
                .map(p -> new PromotionLine(p.getCurrentGradeLevel(), p.getRequestedGradeLevel(), p.getEligibilityDate(), p.getStatus().name()))
                .toList();
        List<NominationLine> nominations = successors.findByStaffProfileOrderByIdAsc(s).stream()
                .map(x -> new NominationLine(x.getKeyPost().getId(), x.getKeyPost().getTitle(), x.getReadiness())).toList();
        List<String> pools = poolMembers.findByStaffProfileOrderByIdAsc(s).stream().map(m -> m.getPool().getName()).toList();
        return new StaffSummary(ref(s), succession.retirement(s, today), s.getLastPromotionDate(), s.getPromotionDueDate(),
                appraisalLines, training, promotionLines, nominations, pools);
    }

    private static AppraisalLine line(AppraisalForm f) {
        return new AppraisalLine(f.getCycle() == null ? null : f.getCycle().getYear(), f.getStatus().name(),
                f.getOverallGrading() == null ? null : f.getOverallGrading().name(),
                f.getPromotability() == null ? null : f.getPromotability().name());
    }

    private static TrainingLine line(TrainingEnrollment e) {
        return new TrainingLine(e.getProgram().getTitle(), e.getProgram().getTrainingType().name(),
                e.getProgram().getStartDate(), e.getProgram().getEndDate(), e.getStatus().name());
    }
}
