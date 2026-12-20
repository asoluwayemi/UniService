package com.uniservice.committees.repository;

import com.uniservice.committees.entity.*;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommitteeRepository extends JpaRepository<Committee, Long> {
    List<Committee> findAllByOrderByNameAsc();
    List<Committee> findBySecretary(StaffProfile secretary);
}
