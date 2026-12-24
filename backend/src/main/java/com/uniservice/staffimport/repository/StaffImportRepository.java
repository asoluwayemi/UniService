package com.uniservice.staffimport.repository;

import com.uniservice.staffimport.entity.StaffImport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StaffImportRepository extends JpaRepository<StaffImport, Long> {
    List<StaffImport> findTop100ByOrderByCreatedAtDesc();
}
