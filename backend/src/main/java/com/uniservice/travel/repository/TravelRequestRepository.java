package com.uniservice.travel.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.travel.entity.TravelRequest;
import com.uniservice.travel.entity.TravelStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface TravelRequestRepository extends JpaRepository<TravelRequest, Long> {
    List<TravelRequest> findByStaffProfileOrderByDepartureDateDescIdDesc(StaffProfile staffProfile);
    List<TravelRequest> findByStatusAndHeadApproverOrderByCreatedAtAsc(TravelStatus status, User headApprover);
    long countByStatusAndHeadApprover(TravelStatus status, User headApprover);
    List<TravelRequest> findByStatusOrderByCreatedAtAsc(TravelStatus status);
    long countByStatus(TravelStatus status);
    List<TravelRequest> findTop1000ByOrderByDepartureDateDescIdDesc();
    /** Approved trips that have ended with no report yet; the caller decides which are overdue. */
    List<TravelRequest> findByStatusAndReportSubmittedAtIsNullAndReturnDateBeforeOrderByReturnDateAsc(TravelStatus status, LocalDate date);
}
