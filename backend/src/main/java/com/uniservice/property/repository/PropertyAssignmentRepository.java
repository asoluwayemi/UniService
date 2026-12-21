package com.uniservice.property.repository;

import com.uniservice.property.entity.PropertyAssignment;
import com.uniservice.property.entity.PropertyItem;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PropertyAssignmentRepository extends JpaRepository<PropertyAssignment, Long> {
    List<PropertyAssignment> findByItemOrderByIssuedOnDescIdDesc(PropertyItem item);
    List<PropertyAssignment> findByStaffProfileOrderByIssuedOnDescIdDesc(StaffProfile staffProfile);
    /** Items the staff member still holds, oldest first. */
    List<PropertyAssignment> findByStaffProfileAndReturnedOnIsNullOrderByIssuedOnAscIdAsc(StaffProfile staffProfile);
    List<PropertyAssignment> findByReturnedOnIsNull();
    Optional<PropertyAssignment> findFirstByItemAndReturnedOnIsNull(PropertyItem item);
    boolean existsByItem(PropertyItem item);
}
