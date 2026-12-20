package com.uniservice.payroll.repository;

import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PayslipRepository extends JpaRepository<Payslip, Long> {
    List<Payslip> findByRunOrderByStaffProfileStaffNumberAsc(PayrollRun run);
    List<Payslip> findByStaffProfileAndRunStatusOrderByRunPeriodDesc(StaffProfile staffProfile, RunStatus status);
    void deleteByRun(PayrollRun run);
}
