package com.uniservice.exitinterviews.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.exitinterviews.entity.ExitInterview;
import com.uniservice.exitinterviews.entity.ExitInterviewStatus;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExitInterviewRepository extends JpaRepository<ExitInterview, Long> {
    boolean existsBySeparationRequest(SeparationRequest separationRequest);
    List<ExitInterview> findByStaffProfile_UserOrderByInvitedAtDesc(User user);
    List<ExitInterview> findAllByOrderByInvitedAtDesc();
    List<ExitInterview> findByStatusOrderByInvitedAtDesc(ExitInterviewStatus status);
    long countByStatusAndSeparationRequest_Status(ExitInterviewStatus status, SeparationStatus separationStatus);
}
