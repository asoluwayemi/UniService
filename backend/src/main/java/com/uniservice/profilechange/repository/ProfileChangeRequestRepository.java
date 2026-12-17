package com.uniservice.profilechange.repository;

import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.entity.ProfileChangeRequest;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProfileChangeRequestRepository extends JpaRepository<ProfileChangeRequest, Long> {
    List<ProfileChangeRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<ProfileChangeRequest> findByStatusOrderByCreatedAtAsc(ChangeStatus status);
    List<ProfileChangeRequest> findTop200ByOrderByCreatedAtDesc();
    boolean existsByStaffProfileAndChangeTypeAndStatus(StaffProfile staffProfile, ChangeType changeType, ChangeStatus status);
    long countByStatus(ChangeStatus status);
}
