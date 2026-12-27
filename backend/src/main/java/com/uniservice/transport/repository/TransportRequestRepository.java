package com.uniservice.transport.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.transport.entity.Driver;
import com.uniservice.transport.entity.TransportRequest;
import com.uniservice.transport.entity.TransportStatus;
import com.uniservice.transport.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface TransportRequestRepository extends JpaRepository<TransportRequest, Long> {
    List<TransportRequest> findByStaffProfileOrderByDepartAtDescIdDesc(StaffProfile staffProfile);
    List<TransportRequest> findByStatusAndHeadApproverOrderByDepartAtAsc(TransportStatus status, User headApprover);
    long countByStatusAndHeadApprover(TransportStatus status, User headApprover);
    long countByStatus(TransportStatus status);
    List<TransportRequest> findByDriverOrderByDepartAtDesc(Driver driver);
    List<TransportRequest> findByVehicleAndStatusOrderByDepartAtDesc(Vehicle vehicle, TransportStatus status);
    List<TransportRequest> findTop1000ByOrderByDepartAtDescIdDesc();
    /** Requests in the given states whose time out to back overlaps the window from {@code from} to {@code to}. */
    List<TransportRequest> findByStatusInAndDepartAtBeforeAndReturnAtAfter(Collection<TransportStatus> statuses, LocalDateTime to, LocalDateTime from);
    List<TransportRequest> findByStatusInAndDepartAtGreaterThanEqualAndDepartAtLessThanOrderByDepartAtAsc(Collection<TransportStatus> statuses, LocalDateTime from, LocalDateTime to);
}
