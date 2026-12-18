package com.uniservice.tenure.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.tenure.entity.TenureEvent;
import com.uniservice.tenure.entity.TenureEventType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface TenureEventRepository extends JpaRepository<TenureEvent, Long> {
    List<TenureEvent> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);

    boolean existsByStaffProfileAndEventTypeAndNewDate(StaffProfile staffProfile, TenureEventType type, LocalDate newDate);
}
