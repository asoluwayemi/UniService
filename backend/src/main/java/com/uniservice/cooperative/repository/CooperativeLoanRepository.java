package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CoopLoanStatus;
import com.uniservice.cooperative.entity.CooperativeLoan;
import com.uniservice.cooperative.entity.CooperativeMembership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CooperativeLoanRepository extends JpaRepository<CooperativeLoan, Long> {
    List<CooperativeLoan> findByMembershipOrderByCreatedAtDescIdDesc(CooperativeMembership membership);
    List<CooperativeLoan> findByMembershipAndStatusIn(CooperativeMembership membership, Collection<CoopLoanStatus> statuses);
    List<CooperativeLoan> findAllByOrderByCreatedAtDescIdDesc();
    long countByStatus(CoopLoanStatus status);
}
