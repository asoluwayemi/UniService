package com.uniservice.research.repository;

import com.uniservice.academic.entity.AcademicPublication;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** The research module's view of the academic package's publications. */
public interface ResearchPublicationRepository extends JpaRepository<AcademicPublication, Long> {
    List<AcademicPublication> findByStaffProfile(StaffProfile staffProfile);

    List<AcademicPublication> findByVerifiedAtIsNullOrderByIdAsc();

    long countByVerifiedAtIsNull();
}
