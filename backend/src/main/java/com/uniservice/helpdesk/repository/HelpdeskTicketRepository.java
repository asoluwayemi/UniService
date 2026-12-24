package com.uniservice.helpdesk.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.helpdesk.entity.HelpdeskTicket;
import com.uniservice.helpdesk.entity.TicketStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface HelpdeskTicketRepository extends JpaRepository<HelpdeskTicket, Long> {
    List<HelpdeskTicket> findByStaffProfileOrderByCreatedAtDescIdDesc(StaffProfile staffProfile);
    List<HelpdeskTicket> findByStatusInOrderByCreatedAtAsc(Collection<TicketStatus> statuses);
    List<HelpdeskTicket> findTop2000ByOrderByCreatedAtDescIdDesc();
    List<HelpdeskTicket> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(Instant from, Instant to);
    List<HelpdeskTicket> findByStatusAndResolvedAtBefore(TicketStatus status, Instant before);
    long countByStatusAndAssigneeIsNull(TicketStatus status);

    @Query(value = "SELECT nextval('helpdesk_ticket_serial')", nativeQuery = true)
    long nextSerial();

    /** Enabled users whose roles carry the given permission: the HR officers a ticket can be assigned to. */
    @Query("SELECT DISTINCT u FROM User u JOIN u.roles r JOIN r.permissions p WHERE p.name = :permission AND u.enabled = true")
    List<User> findEnabledUsersWithPermission(@Param("permission") String permission);
}
