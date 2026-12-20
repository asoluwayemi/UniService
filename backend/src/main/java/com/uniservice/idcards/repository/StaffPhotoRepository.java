package com.uniservice.idcards.repository;

import com.uniservice.idcards.entity.StaffPhoto;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface StaffPhotoRepository extends JpaRepository<StaffPhoto, Long> {
    Optional<StaffPhoto> findByStaffProfile(StaffProfile staffProfile);
    boolean existsByStaffProfile(StaffProfile staffProfile);

    @Query("select p.staffProfile.id from StaffPhoto p")
    List<Long> staffIdsWithPhoto();
}
