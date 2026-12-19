package com.uniservice.letters.repository;

import com.uniservice.letters.entity.LetterTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LetterTemplateRepository extends JpaRepository<LetterTemplate, Long> {
    List<LetterTemplate> findAllByOrderByNameAsc();
    List<LetterTemplate> findBySelfServiceTrueAndActiveTrueOrderByNameAsc();
    boolean existsByCodeIgnoreCase(String code);
}
