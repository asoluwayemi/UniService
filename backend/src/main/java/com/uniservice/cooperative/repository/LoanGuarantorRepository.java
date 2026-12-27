package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CooperativeLoan;
import com.uniservice.cooperative.entity.CooperativeMembership;
import com.uniservice.cooperative.entity.GuarantorStatus;
import com.uniservice.cooperative.entity.LoanGuarantor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface LoanGuarantorRepository extends JpaRepository<LoanGuarantor, Long> {
    List<LoanGuarantor> findByLoanOrderByIdAsc(CooperativeLoan loan);
    List<LoanGuarantor> findByMembershipInAndStatus(Collection<CooperativeMembership> memberships, GuarantorStatus status);
}
