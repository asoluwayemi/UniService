package com.uniservice.unions.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.unions.entity.StaffUnion;
import com.uniservice.unions.entity.UnionMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UnionMembershipRepository extends JpaRepository<UnionMembership, Long> {
    /** Newest first. */
    List<UnionMembership> findByStaffProfileOrderByJoinDateDescIdDesc(StaffProfile staffProfile);

    @Query("select m from UnionMembership m where m.staffProfile = :staff and m.exitDate is null")
    Optional<UnionMembership> findCurrent(@Param("staff") StaffProfile staff);

    @Query("select m from UnionMembership m join fetch m.union u join fetch m.staffProfile order by u.code, m.joinDate desc, m.id desc")
    List<UnionMembership> findAllWithUnionAndStaff();

    long countByUnionAndExitDateIsNull(StaffUnion union);
}
