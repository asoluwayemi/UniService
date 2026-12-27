package com.uniservice.transport.repository;

import com.uniservice.transport.entity.MaintenanceRecord;
import com.uniservice.transport.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface MaintenanceRecordRepository extends JpaRepository<MaintenanceRecord, Long> {
    List<MaintenanceRecord> findByVehicleOrderByDoneOnDescIdDesc(Vehicle vehicle);
    List<MaintenanceRecord> findByDoneOnBetween(LocalDate from, LocalDate to);
}
