package com.uniservice.sabbatical.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.sabbatical.entity.SabbaticalApplication;
import com.uniservice.sabbatical.entity.SabbaticalStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SabbaticalApplicationRepository extends JpaRepository<SabbaticalApplication, Long> {
    List<SabbaticalApplication> findByStaffProfileOrderByStartDateDescIdDesc(StaffProfile staffProfile);
    List<SabbaticalApplication> findByStatusAndHeadApproverOrderByCreatedAtAsc(SabbaticalStatus status, User headApprover);
    List<SabbaticalApplication> findByStatusAndDeanApproverOrderByCreatedAtAsc(SabbaticalStatus status, User deanApprover);
    long countByStatusAndHeadApprover(SabbaticalStatus status, User headApprover);
    long countByStatusAndDeanApprover(SabbaticalStatus status, User deanApprover);
    long countByStatus(SabbaticalStatus status);
    List<SabbaticalApplication> findByStatusOrderByStartDateAsc(SabbaticalStatus status);
    List<SabbaticalApplication> findTop1000ByOrderByStartDateDescIdDesc();
    boolean existsByStaffProfileAndStatusIn(StaffProfile staffProfile, Collection<SabbaticalStatus> statuses);
}
