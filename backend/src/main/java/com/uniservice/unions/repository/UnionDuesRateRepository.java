package com.uniservice.unions.repository;

import com.uniservice.unions.entity.StaffUnion;
import com.uniservice.unions.entity.UnionDuesRate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UnionDuesRateRepository extends JpaRepository<UnionDuesRate, Long> {
    /** Newest first. */
    List<UnionDuesRate> findByUnionOrderByEffectiveFromDesc(StaffUnion union);
    boolean existsByUnionAndEffectiveFrom(StaffUnion union, String effectiveFrom);
}
