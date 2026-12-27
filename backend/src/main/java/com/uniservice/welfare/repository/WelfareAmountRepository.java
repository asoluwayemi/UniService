package com.uniservice.welfare.repository;

import com.uniservice.welfare.entity.WelfareAmount;
import com.uniservice.welfare.entity.WelfareType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WelfareAmountRepository extends JpaRepository<WelfareAmount, Long> {
    Optional<WelfareAmount> findByWelfareType(WelfareType type);
}
