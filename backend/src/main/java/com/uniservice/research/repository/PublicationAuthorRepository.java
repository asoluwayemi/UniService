package com.uniservice.research.repository;

import com.uniservice.academic.entity.AcademicPublication;
import com.uniservice.research.entity.PublicationAuthor;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PublicationAuthorRepository extends JpaRepository<PublicationAuthor, Long> {
    List<PublicationAuthor> findByPublicationOrderByPositionAsc(AcademicPublication publication);

    List<PublicationAuthor> findByPublicationIn(Collection<AcademicPublication> publications);

    void deleteByPublication(AcademicPublication publication);

    /** Publications on which this staff member is a linked author (including ones they recorded themselves). */
    @Query("select distinct a.publication from PublicationAuthor a where a.staffProfile = :staff")
    List<AcademicPublication> findPublicationsLinkedTo(@Param("staff") StaffProfile staff);
}
