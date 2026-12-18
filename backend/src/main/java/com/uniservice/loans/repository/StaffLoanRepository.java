package com.uniservice.loans.repository;

import com.uniservice.loans.entity.LoanStatus;
import com.uniservice.loans.entity.StaffLoan;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface StaffLoanRepository extends JpaRepository<StaffLoan, Long> {
    List<StaffLoan> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<StaffLoan> findByStaffProfileAndStatus(StaffProfile staffProfile, LoanStatus status);
    List<StaffLoan> findByStatusInOrderByCreatedAtDesc(Collection<LoanStatus> statuses);
    boolean existsByStaffProfileAndStatus(StaffProfile staffProfile, LoanStatus status);
    long countByStatus(LoanStatus status);
}
