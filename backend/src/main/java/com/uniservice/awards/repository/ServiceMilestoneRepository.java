package com.uniservice.awards.repository;

import com.uniservice.awards.entity.ServiceMilestone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServiceMilestoneRepository extends JpaRepository<ServiceMilestone, Long> {
    List<ServiceMilestone> findAllByOrderByYearsAsc();
}
