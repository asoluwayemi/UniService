package com.uniservice.succession.repository;

import com.uniservice.succession.entity.DevelopmentAction;
import com.uniservice.succession.entity.Successor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DevelopmentActionRepository extends JpaRepository<DevelopmentAction, Long> {
    List<DevelopmentAction> findBySuccessorOrderByIdAsc(Successor successor);
}
