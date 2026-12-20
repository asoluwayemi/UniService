package com.uniservice.documents.repository;

import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface StaffDocumentRepository extends JpaRepository<StaffDocument, Long> {
    List<StaffDocument> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<StaffDocument> findByExpiryDateLessThanEqualOrderByExpiryDateAsc(LocalDate date);
}
