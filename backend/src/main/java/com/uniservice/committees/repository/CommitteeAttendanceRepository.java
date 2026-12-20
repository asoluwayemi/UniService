package com.uniservice.committees.repository;

import com.uniservice.committees.entity.*;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommitteeAttendanceRepository extends JpaRepository<CommitteeAttendance, Long> {
    List<CommitteeAttendance> findByMeeting(CommitteeMeeting meeting);
    void deleteByMeeting(CommitteeMeeting meeting);
}
