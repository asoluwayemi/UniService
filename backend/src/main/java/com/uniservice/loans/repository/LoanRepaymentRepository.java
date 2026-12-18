package com.uniservice.loans.repository;

import com.uniservice.loans.entity.LoanRepayment;
import com.uniservice.loans.entity.RepaymentSource;
import com.uniservice.loans.entity.StaffLoan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface LoanRepaymentRepository extends JpaRepository<LoanRepayment, Long> {
    List<LoanRepayment> findByLoanOrderByPaidOnAscIdAsc(StaffLoan loan);

    @Query("select coalesce(sum(r.amount), 0) from LoanRepayment r where r.loan = :loan")
    BigDecimal totalRepaid(@Param("loan") StaffLoan loan);

    boolean existsByLoanAndSourceAndPeriod(StaffLoan loan, RepaymentSource source, String period);
}
