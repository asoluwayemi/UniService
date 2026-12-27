package com.uniservice.feedback360.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.feedback360.entity.FeedbackParticipant;
import com.uniservice.feedback360.entity.FeedbackRound;
import com.uniservice.feedback360.entity.ParticipantStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface FeedbackParticipantRepository extends JpaRepository<FeedbackParticipant, Long> {
    List<FeedbackParticipant> findBySubjectOrderByIdDesc(StaffProfile subject);
    List<FeedbackParticipant> findBySupervisorAndStatusInOrderByIdDesc(User supervisor, Collection<ParticipantStatus> statuses);
    List<FeedbackParticipant> findByRoundOrderByIdAsc(FeedbackRound round);
    List<FeedbackParticipant> findByAppraisalForm_Id(Long appraisalFormId);
}
