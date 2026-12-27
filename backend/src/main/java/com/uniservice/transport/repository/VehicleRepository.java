package com.uniservice.transport.repository;

import com.uniservice.transport.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
    List<Vehicle> findAllByOrderByPlateNumberAsc();
    boolean existsByPlateNumberIgnoreCase(String plateNumber);
    boolean existsByPlateNumberIgnoreCaseAndIdNot(String plateNumber, Long id);
    boolean existsByPropertyItemId(Long propertyItemId);
    boolean existsByPropertyItemIdAndIdNot(Long propertyItemId, Long id);
}
