package com.uniservice.declarations.repository;

import com.uniservice.declarations.entity.DeclarationPeriod;
import com.uniservice.declarations.entity.PeriodStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeclarationPeriodRepository extends JpaRepository<DeclarationPeriod, Long> {
    List<DeclarationPeriod> findTop200ByOrderByCreatedAtDesc();
    List<DeclarationPeriod> findByStatusOrderByDeadlineAsc(PeriodStatus status);
}
