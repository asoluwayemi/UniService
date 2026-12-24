package com.uniservice.helpdesk.repository;

import com.uniservice.helpdesk.entity.HelpdeskCategory;
import com.uniservice.helpdesk.entity.HelpdeskServiceTarget;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HelpdeskServiceTargetRepository extends JpaRepository<HelpdeskServiceTarget, Long> {
    Optional<HelpdeskServiceTarget> findByCategory(HelpdeskCategory category);
}
