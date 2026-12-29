package com.uniservice.speakup.repository;

import com.uniservice.speakup.entity.CaseMessage;
import com.uniservice.speakup.entity.SpeakUpCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CaseMessageRepository extends JpaRepository<CaseMessage, Long> {
    @Query("select m from CaseMessage m where m.speakUpCase = :c order by m.id")
    List<CaseMessage> forCase(@Param("c") SpeakUpCase c);
}
