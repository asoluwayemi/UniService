package com.uniservice.awards.repository;

import com.uniservice.awards.entity.LongServiceAward;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface LongServiceAwardRepository extends JpaRepository<LongServiceAward, Long> {
    boolean existsByStaffProfileAndMilestoneYears(StaffProfile staffProfile, int milestoneYears);
    List<LongServiceAward> findByStaffProfileOrderByMilestoneYearsAsc(StaffProfile staffProfile);
    List<LongServiceAward> findByDatePresentedBetweenOrderByDatePresentedDescIdDesc(LocalDate from, LocalDate to);
    List<LongServiceAward> findTop300ByOrderByDatePresentedDescIdDesc();

    /** Every award as {staff profile id, milestone years, award id}, to mark which milestones are already celebrated. */
    @Query("select a.staffProfile.id, a.milestoneYears, a.id from LongServiceAward a")
    List<Object[]> awardKeys();
}
