package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CooperativeMembership;
import com.uniservice.cooperative.entity.CooperativeRequest;
import com.uniservice.cooperative.entity.RequestKind;
import com.uniservice.cooperative.entity.RequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CooperativeRequestRepository extends JpaRepository<CooperativeRequest, Long> {
    List<CooperativeRequest> findByMembershipOrderByCreatedAtDescIdDesc(CooperativeMembership membership);
    List<CooperativeRequest> findByMembershipAndKindAndStatus(CooperativeMembership membership, RequestKind kind, RequestStatus status);
    List<CooperativeRequest> findByMembershipAndKindAndStatusIn(CooperativeMembership membership, RequestKind kind, Collection<RequestStatus> statuses);
    List<CooperativeRequest> findAllByOrderByCreatedAtDescIdDesc();
    long countByStatus(RequestStatus status);
    long countByKindAndStatus(RequestKind kind, RequestStatus status);
}
