package com.uniservice.letters.repository;

import com.uniservice.letters.entity.IssuedLetter;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface IssuedLetterRepository extends JpaRepository<IssuedLetter, Long> {
    List<IssuedLetter> findByStaffProfileOrderByIssuedAtDesc(StaffProfile staffProfile);
    List<IssuedLetter> findTop200ByOrderByIssuedAtDesc();
    Optional<IssuedLetter> findByVerificationCode(String verificationCode);
    boolean existsByVerificationCode(String verificationCode);

    @Query(value = "SELECT nextval('issued_letter_serial')", nativeQuery = true)
    long nextSerial();
}
