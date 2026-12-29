package com.uniservice.engagements.repository;

import com.uniservice.engagements.entity.Engagement;
import com.uniservice.engagements.entity.EngagementReminder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EngagementReminderRepository extends JpaRepository<EngagementReminder, Long> {

    // "daysBefore" would read as the Before keyword in a derived name, so these are written out.
    @Query("select count(r) > 0 from EngagementReminder r where r.engagement = :engagement and r.daysBefore = :days")
    boolean wasSent(@Param("engagement") Engagement engagement, @Param("days") int days);

    @Modifying
    @Query("delete from EngagementReminder r where r.engagement = :engagement")
    void deleteForEngagement(@Param("engagement") Engagement engagement);
}
