package com.uniservice.engagements.repository;

import com.uniservice.engagements.entity.Engagement;
import com.uniservice.engagements.entity.EngagementStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EngagementRepository extends JpaRepository<Engagement, Long> {

    List<Engagement> findAllByOrderByEndDateDescIdDesc();

    List<Engagement> findByStatusOrderByEndDateAsc(EngagementStatus status);

    List<Engagement> findByStaffProfileOrderByStartDateDesc(StaffProfile staffProfile);

    Optional<Engagement> findByRenewedFrom(Engagement renewedFrom);

    /** Engagements whose dates overlap the period from {@code from} to {@code to}, whatever their status. */
    @Query("select e from Engagement e where e.startDate <= :to and e.endDate >= :from order by e.orgUnit.name, e.id")
    List<Engagement> overlapping(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
