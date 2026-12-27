package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CooperativeSociety;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CooperativeSocietyRepository extends JpaRepository<CooperativeSociety, Long> {
    List<CooperativeSociety> findAllByOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
