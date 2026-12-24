package com.uniservice.housing.repository;

import com.uniservice.housing.entity.HousingUnit;
import com.uniservice.housing.entity.UnitStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HousingUnitRepository extends JpaRepository<HousingUnit, Long> {
    List<HousingUnit> findAllByOrderByEstateAscBlockAscUnitNumberAsc();
    List<HousingUnit> findByStatus(UnitStatus status);
}
