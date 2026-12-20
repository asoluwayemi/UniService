package com.uniservice.medical.repository;

import com.uniservice.medical.entity.SickNote;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SickNoteRepository extends JpaRepository<SickNote, Long> {
    List<SickNote> findByStaffProfileOrderByStartDateDescIdDesc(StaffProfile staffProfile);
}
