package com.uniservice.separation.repository;

import com.uniservice.separation.entity.ClearanceStatus;
import com.uniservice.separation.entity.ExitClearanceTask;
import com.uniservice.separation.entity.SeparationRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExitClearanceTaskRepository extends JpaRepository<ExitClearanceTask, Long> {
    List<ExitClearanceTask> findBySeparationRequestOrderByIdAsc(SeparationRequest request);
    long countBySeparationRequestAndStatus(SeparationRequest request, ClearanceStatus status);
}
