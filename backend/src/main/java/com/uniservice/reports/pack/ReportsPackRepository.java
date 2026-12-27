package com.uniservice.reports.pack;

import com.uniservice.discipline.entity.CaseOutcome;
import com.uniservice.discipline.entity.DisciplinaryCase;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.entity.ProfileChangeRequest;
import com.uniservice.promotion.entity.PromotionApplication;
import com.uniservice.promotion.entity.PromotionApplicationStatus;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.staff.entity.AcademicQualification;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.training.entity.TrainingEnrollment;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/** Read-only queries behind the reports pack, kept here so the modules they read stay untouched. */
public interface ReportsPackRepository extends Repository<StaffProfile, Long> {

    /** Everyone appointed on or before the date, a page at a time, with their user and unit. */
    @Query("select p from StaffProfile p join fetch p.user left join fetch p.orgUnit where p.dateOfHire <= :asAt order by p.id")
    Slice<StaffProfile> staffAppointedBy(@Param("asAt") LocalDate asAt, Pageable page);

    @Query("select q from AcademicQualification q where q.staffProfile.id in :ids")
    List<AcademicQualification> qualificationsOf(@Param("ids") Collection<Long> ids);

    /**
     * Staff id and last working day of separations that took or will take effect: the last working day decides
     * whether someone was serving on a date.
     */
    @Query("select s.staffProfile.id, s.lastWorkingDay from SeparationRequest s where s.status in :statuses")
    List<Object[]> separationDates(@Param("statuses") Collection<SeparationStatus> statuses);

    @Query("select s from SeparationRequest s join fetch s.staffProfile p join fetch p.user left join fetch p.orgUnit "
            + "where s.status in :statuses and s.lastWorkingDay between :from and :to order by s.lastWorkingDay")
    List<SeparationRequest> separationsBetween(@Param("statuses") Collection<SeparationStatus> statuses,
                                               @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select p from StaffProfile p join fetch p.user left join fetch p.orgUnit "
            + "where p.dateOfHire between :from and :to order by p.dateOfHire, p.staffNumber")
    List<StaffProfile> appointedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select a from PromotionApplication a join fetch a.staffProfile p join fetch p.user left join fetch p.orgUnit "
            + "where a.status in :statuses and a.reviewedAt >= :from and a.reviewedAt < :to order by a.reviewedAt")
    List<PromotionApplication> promotionsBetween(@Param("statuses") Collection<PromotionApplicationStatus> statuses,
                                                 @Param("from") Instant from, @Param("to") Instant to);

    @Query("select c from ProfileChangeRequest c join fetch c.staffProfile p join fetch p.user left join fetch p.orgUnit "
            + "where c.changeType = :type and c.status = :status and c.reviewedAt >= :from and c.reviewedAt < :to order by c.reviewedAt")
    List<ProfileChangeRequest> changesBetween(@Param("type") ChangeType type, @Param("status") ChangeStatus status,
                                              @Param("from") Instant from, @Param("to") Instant to);

    @Query("select d from DisciplinaryCase d join fetch d.staffProfile p join fetch p.user left join fetch p.orgUnit "
            + "where d.outcome = :outcome and d.decidedAt >= :from and d.decidedAt < :to order by d.decidedAt")
    List<DisciplinaryCase> outcomesBetween(@Param("outcome") CaseOutcome outcome, @Param("from") Instant from, @Param("to") Instant to);

    /** Leave that overlaps the period. */
    @Query("select l from LeaveRequest l join fetch l.staffProfile p join fetch p.user "
            + "where l.status = :status and l.startDate <= :to and l.endDate >= :from")
    List<LeaveRequest> leaveOverlapping(@Param("status") LeaveStatus status, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Enrolments on programmes that start within the period. */
    @Query("select e from TrainingEnrollment e join fetch e.program pr join fetch e.staffProfile p "
            + "where pr.startDate between :from and :to order by pr.startDate, pr.title")
    List<TrainingEnrollment> trainingStartingBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
