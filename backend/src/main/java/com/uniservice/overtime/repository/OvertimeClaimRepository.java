package com.uniservice.overtime.repository;

import com.uniservice.overtime.entity.OvertimeClaim;
import com.uniservice.overtime.entity.OvertimeStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface OvertimeClaimRepository extends JpaRepository<OvertimeClaim, Long> {
    List<OvertimeClaim> findByStaffProfileOrderByWorkDateDescIdDesc(StaffProfile staffProfile);
    List<OvertimeClaim> findByStaffProfileAndWorkDateBetween(StaffProfile staffProfile, LocalDate from, LocalDate to);
    List<OvertimeClaim> findByStaffProfileAndStatusAndWorkDateLessThanEqualOrderByWorkDateAscIdAsc(
            StaffProfile staffProfile, OvertimeStatus status, LocalDate onOrBefore);
    List<OvertimeClaim> findByStatusOrderByWorkDateAscIdAsc(OvertimeStatus status);
    List<OvertimeClaim> findByStatusInOrderByWorkDateDescIdDesc(Collection<OvertimeStatus> statuses);
    List<OvertimeClaim> findByWorkDateBetweenOrderByWorkDateDescIdDesc(LocalDate from, LocalDate to);
}
