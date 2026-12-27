package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CooperativeMembership;
import com.uniservice.cooperative.entity.CooperativeSociety;
import com.uniservice.cooperative.entity.MembershipStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CooperativeMembershipRepository extends JpaRepository<CooperativeMembership, Long> {
    List<CooperativeMembership> findByStaffProfileOrderByAppliedOnDescIdDesc(StaffProfile staffProfile);
    List<CooperativeMembership> findByStaffProfileAndStatus(StaffProfile staffProfile, MembershipStatus status);
    Optional<CooperativeMembership> findBySocietyAndStaffProfileAndStatus(CooperativeSociety society, StaffProfile staffProfile, MembershipStatus status);
    boolean existsBySocietyAndStaffProfileAndStatusIn(CooperativeSociety society, StaffProfile staffProfile, Collection<MembershipStatus> statuses);
    List<CooperativeMembership> findByStatusInOrderByAppliedOnDescIdDesc(Collection<MembershipStatus> statuses);
    List<CooperativeMembership> findBySocietyAndStatus(CooperativeSociety society, MembershipStatus status);
    long countByStatus(MembershipStatus status);
}
