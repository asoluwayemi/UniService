package com.uniservice.committees.repository;

import com.uniservice.committees.entity.*;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommitteeActionItemRepository extends JpaRepository<CommitteeActionItem, Long> {
    List<CommitteeActionItem> findByMeetingOrderByCreatedAtAsc(CommitteeMeeting meeting);
    List<CommitteeActionItem> findByOwnerOrderByDueOnAsc(StaffProfile owner);
    List<CommitteeActionItem> findByOwnerAndStatus(StaffProfile owner, ActionItemStatus status);
}
