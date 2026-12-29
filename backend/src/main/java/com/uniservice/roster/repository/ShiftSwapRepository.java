package com.uniservice.roster.repository;

import com.uniservice.roster.entity.RosterShift;
import com.uniservice.roster.entity.ShiftSwap;
import com.uniservice.roster.entity.SwapStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ShiftSwapRepository extends JpaRepository<ShiftSwap, Long> {
    List<ShiftSwap> findByStatusOrderByCreatedAtAscIdAsc(SwapStatus status);

    List<ShiftSwap> findByColleagueAndStatus(StaffProfile colleague, SwapStatus status);

    @Query("select w from ShiftSwap w where w.requester = :staff or w.colleague = :staff order by w.createdAt desc, w.id desc")
    List<ShiftSwap> findInvolving(@Param("staff") StaffProfile staff);

    /** Open swaps that would move either of these shifts. */
    @Query("select w from ShiftSwap w where w.status in :statuses and (w.shift in :shifts or w.colleagueShift in :shifts)")
    List<ShiftSwap> findOpenFor(@Param("shifts") Collection<RosterShift> shifts, @Param("statuses") Collection<SwapStatus> statuses);
}
