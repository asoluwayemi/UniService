package com.uniservice.leave.repository;

import com.uniservice.leave.entity.*;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<LeaveRequest> findByStatusOrderByCreatedAtAsc(LeaveStatus status);
    List<LeaveRequest> findByHandoverOfficerIdOrderByCreatedAtDesc(Long handoverOfficerId);
    List<LeaveRequest> findByStaffProfileAndStatusIn(StaffProfile staffProfile, List<LeaveStatus> statuses);
    List<LeaveRequest> findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(LeaveStatus status, java.time.LocalDate end, java.time.LocalDate start);
    /** Leave of the given statuses that touches the window [start, end] (both inclusive). */
    List<LeaveRequest> findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(java.util.Collection<LeaveStatus> statuses, java.time.LocalDate end, java.time.LocalDate start);
}
