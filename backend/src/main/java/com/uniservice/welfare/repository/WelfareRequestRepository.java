package com.uniservice.welfare.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.welfare.entity.WelfareRequest;
import com.uniservice.welfare.entity.WelfareStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WelfareRequestRepository extends JpaRepository<WelfareRequest, Long> {
    List<WelfareRequest> findByStaffProfileOrderByCreatedAtDescIdDesc(StaffProfile staffProfile);
    List<WelfareRequest> findAllByOrderByCreatedAtDescIdDesc();
    long countByStatus(WelfareStatus status);
}
