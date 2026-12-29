package com.uniservice.speakup.repository;

import com.uniservice.speakup.entity.CaseNote;
import com.uniservice.speakup.entity.SpeakUpCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CaseNoteRepository extends JpaRepository<CaseNote, Long> {
    @Query("select n from CaseNote n where n.speakUpCase = :c order by n.id")
    List<CaseNote> forCase(@Param("c") SpeakUpCase c);
}
