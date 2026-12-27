package com.uniservice.retirement.repository;

import com.uniservice.retirement.entity.RetirementNotice;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface RetirementNoticeRepository extends JpaRepository<RetirementNotice, Long> {
    // Written out: in a derived name "...AndMonthsBefore" reads "Before" as a keyword and fails at startup.
    @Query("select count(n) > 0 from RetirementNotice n where n.staffProfile = :staffProfile and n.retirementDate = :retirementDate and n.monthsBefore = :monthsBefore")
    boolean existsByStaffProfileAndRetirementDateAndMonthsBefore(@Param("staffProfile") StaffProfile staffProfile,
                                                                @Param("retirementDate") LocalDate retirementDate,
                                                                @Param("monthsBefore") int monthsBefore);
    List<RetirementNotice> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
}
