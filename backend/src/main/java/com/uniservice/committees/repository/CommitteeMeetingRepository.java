package com.uniservice.committees.repository;

import com.uniservice.committees.entity.*;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommitteeMeetingRepository extends JpaRepository<CommitteeMeeting, Long> {
    List<CommitteeMeeting> findByCommitteeOrderByStartsAtDesc(Committee committee);
    List<CommitteeMeeting> findByCommitteeInOrderByStartsAtDesc(java.util.Collection<Committee> committees);
}
