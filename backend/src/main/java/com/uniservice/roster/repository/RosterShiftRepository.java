package com.uniservice.roster.repository;

import com.uniservice.roster.entity.Roster;
import com.uniservice.roster.entity.RosterShift;
import com.uniservice.roster.entity.RosterStatus;
import com.uniservice.roster.entity.ShiftType;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface RosterShiftRepository extends JpaRepository<RosterShift, Long> {
    List<RosterShift> findByRosterOrderByShiftDateAscStartsAtAscIdAsc(Roster roster);

    long countByRoster(Roster roster);

    boolean existsByShiftType(ShiftType shiftType);

    boolean existsByStaffProfileAndShiftDateAndShiftType(StaffProfile staffProfile, LocalDate shiftDate, ShiftType shiftType);

    /** Shifts of these staff, in any roster, that touch the window from {@code from} to {@code to}. */
    @Query("select s from RosterShift s where s.staffProfile in :staff and s.startsAt < :to and s.endsAt > :from")
    List<RosterShift> findTouching(@Param("staff") Collection<StaffProfile> staff, @Param("from") LocalDateTime from,
                                   @Param("to") LocalDateTime to);

    /** One staff member's shifts on rosters in the given state that end after {@code from} and start before {@code to}. */
    @Query("select s from RosterShift s where s.staffProfile = :staff and s.roster.status = :status "
            + "and s.endsAt > :from and s.startsAt < :to order by s.startsAt, s.id")
    List<RosterShift> findForStaff(@Param("staff") StaffProfile staff, @Param("status") RosterStatus status,
                                   @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
