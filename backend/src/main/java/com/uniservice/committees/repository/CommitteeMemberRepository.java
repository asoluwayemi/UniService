package com.uniservice.committees.repository;

import com.uniservice.committees.entity.*;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommitteeMemberRepository extends JpaRepository<CommitteeMember, Long> {
    List<CommitteeMember> findByCommitteeOrderByTermStartAsc(Committee committee);
    List<CommitteeMember> findByStaffProfile(StaffProfile staffProfile);
    List<CommitteeMember> findByEndedOnIsNullAndTermEndIsNotNull();
}
