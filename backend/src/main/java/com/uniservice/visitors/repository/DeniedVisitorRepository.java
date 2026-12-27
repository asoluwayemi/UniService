package com.uniservice.visitors.repository;

import com.uniservice.visitors.entity.DeniedVisitor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeniedVisitorRepository extends JpaRepository<DeniedVisitor, Long> {
    List<DeniedVisitor> findByActiveTrueOrderByFullNameAsc();
    List<DeniedVisitor> findTop200ByOrderByCreatedAtDesc();
}
