package com.uniservice.succession.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.succession.entity.PoolMember;
import com.uniservice.succession.entity.TalentPool;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {
    List<PoolMember> findByPoolOrderByAddedOnAscIdAsc(TalentPool pool);
    List<PoolMember> findByStaffProfileOrderByIdAsc(StaffProfile staffProfile);
    boolean existsByPoolAndStaffProfile(TalentPool pool, StaffProfile staffProfile);
    long countByPool(TalentPool pool);
}
