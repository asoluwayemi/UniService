package com.uniservice.housing.repository;

import com.uniservice.housing.entity.HousingAllocation;
import com.uniservice.housing.entity.HousingUnit;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HousingAllocationRepository extends JpaRepository<HousingAllocation, Long> {
    /** The unit the staff member lives in now, if any. */
    Optional<HousingAllocation> findFirstByStaffProfileAndVacatedOnIsNull(StaffProfile staffProfile);
    Optional<HousingAllocation> findFirstByUnitAndVacatedOnIsNull(HousingUnit unit);
    List<HousingAllocation> findByVacatedOnIsNull();
    List<HousingAllocation> findByStaffProfileOrderByOccupiedOnDescIdDesc(StaffProfile staffProfile);
    List<HousingAllocation> findByUnitOrderByOccupiedOnDescIdDesc(HousingUnit unit);
    List<HousingAllocation> findAllByOrderByOccupiedOnDescIdDesc();
    boolean existsByUnit(HousingUnit unit);
}
