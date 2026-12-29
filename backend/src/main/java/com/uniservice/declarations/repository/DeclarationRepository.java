package com.uniservice.declarations.repository;

import com.uniservice.declarations.entity.Declaration;
import com.uniservice.declarations.entity.DeclarationPeriod;
import com.uniservice.declarations.entity.DeclarationStatus;
import com.uniservice.declarations.entity.ReviewStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeclarationRepository extends JpaRepository<Declaration, Long> {
    List<Declaration> findByPeriod(DeclarationPeriod period);
    List<Declaration> findByStaffProfile(StaffProfile staffProfile);
    List<Declaration> findByPeriodAndStaffProfileOrderByVersionDesc(DeclarationPeriod period, StaffProfile staffProfile);
    long countByStatusAndReviewStatus(DeclarationStatus status, ReviewStatus reviewStatus);
}
