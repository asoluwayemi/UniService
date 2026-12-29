package com.uniservice.unions.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.unions.entity.UnionDuesDeduction;
import com.uniservice.unions.entity.UnionMembership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UnionDuesDeductionRepository extends JpaRepository<UnionDuesDeduction, Long> {
    boolean existsByMembershipAndPeriod(UnionMembership membership, String period);
    List<UnionDuesDeduction> findByPeriodOrderByIdAsc(String period);
    List<UnionDuesDeduction> findByStaffProfileOrderByPeriodDescIdDesc(StaffProfile staffProfile);
}
