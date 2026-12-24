package com.uniservice.housing.repository;

import com.uniservice.housing.entity.HousingAllocation;
import com.uniservice.housing.entity.RentCharge;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RentChargeRepository extends JpaRepository<RentCharge, Long> {
    boolean existsByStaffProfileAndPeriod(StaffProfile staffProfile, String period);
    List<RentCharge> findByAllocationOrderByPeriodDesc(HousingAllocation allocation);
}
