package com.uniservice.letters.repository;

import com.uniservice.letters.entity.LetterRequest;
import com.uniservice.letters.entity.LetterRequestStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface LetterRequestRepository extends JpaRepository<LetterRequest, Long> {
    List<LetterRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<LetterRequest> findByStatusInOrderByCreatedAtAsc(Collection<LetterRequestStatus> statuses);
    List<LetterRequest> findTop200ByOrderByCreatedAtDesc();
    long countByStatus(LetterRequestStatus status);
    boolean existsByStaffProfileAndTemplate_IdAndStatus(StaffProfile staffProfile, Long templateId, LetterRequestStatus status);
}
