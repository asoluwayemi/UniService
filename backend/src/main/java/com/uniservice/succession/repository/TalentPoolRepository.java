package com.uniservice.succession.repository;

import com.uniservice.succession.entity.TalentPool;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TalentPoolRepository extends JpaRepository<TalentPool, Long> {
    List<TalentPool> findAllByOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
