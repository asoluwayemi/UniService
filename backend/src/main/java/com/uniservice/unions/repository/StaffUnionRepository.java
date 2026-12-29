package com.uniservice.unions.repository;

import com.uniservice.unions.entity.StaffUnion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StaffUnionRepository extends JpaRepository<StaffUnion, Long> {
    List<StaffUnion> findAllByOrderByCodeAsc();
    boolean existsByCodeIgnoreCase(String code);
}
