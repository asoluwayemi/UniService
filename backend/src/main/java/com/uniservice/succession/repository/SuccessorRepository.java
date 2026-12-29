package com.uniservice.succession.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.succession.entity.KeyPost;
import com.uniservice.succession.entity.Successor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SuccessorRepository extends JpaRepository<Successor, Long> {
    List<Successor> findByKeyPostOrderByIdAsc(KeyPost keyPost);
    List<Successor> findByStaffProfileOrderByIdAsc(StaffProfile staffProfile);
    boolean existsByKeyPostAndStaffProfile(KeyPost keyPost, StaffProfile staffProfile);
}
