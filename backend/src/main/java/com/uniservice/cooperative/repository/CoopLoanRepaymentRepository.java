package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CoopLoanRepayment;
import com.uniservice.cooperative.entity.CooperativeLoan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CoopLoanRepaymentRepository extends JpaRepository<CoopLoanRepayment, Long> {
    List<CoopLoanRepayment> findByLoanOrderByPaidOnAscIdAsc(CooperativeLoan loan);
    boolean existsByLoanAndPeriod(CooperativeLoan loan, String period);
    List<CoopLoanRepayment> findByPeriodOrderByIdAsc(String period);
}
