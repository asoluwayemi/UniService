package com.uniservice.transport.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.transport.entity.Driver;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DriverRepository extends JpaRepository<Driver, Long> {
    List<Driver> findAllByOrderByIdAsc();
    Optional<Driver> findByStaffProfile(StaffProfile staffProfile);
    boolean existsByStaffProfileId(Long staffProfileId);
}
