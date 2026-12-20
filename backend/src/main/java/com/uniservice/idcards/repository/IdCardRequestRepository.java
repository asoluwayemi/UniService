package com.uniservice.idcards.repository;

import com.uniservice.idcards.entity.IdCardRequest;
import com.uniservice.idcards.entity.IdCardRequestStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface IdCardRequestRepository extends JpaRepository<IdCardRequest, Long> {
    List<IdCardRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<IdCardRequest> findByStatusInOrderByCreatedAtAsc(Collection<IdCardRequestStatus> statuses);
    List<IdCardRequest> findTop200ByOrderByCreatedAtDesc();
    long countByStatus(IdCardRequestStatus status);
    boolean existsByStaffProfileAndStatus(StaffProfile staffProfile, IdCardRequestStatus status);
}
