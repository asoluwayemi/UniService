package com.uniservice.idcards.repository;

import com.uniservice.idcards.entity.IdCard;
import com.uniservice.idcards.entity.IdCardStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface IdCardRepository extends JpaRepository<IdCard, Long> {
    List<IdCard> findByStaffProfileOrderByIssuedOnDescIdDesc(StaffProfile staffProfile);
    List<IdCard> findByStaffProfileAndStatus(StaffProfile staffProfile, IdCardStatus status);
    List<IdCard> findTop300ByOrderByIdDesc();
    List<IdCard> findByStatus(IdCardStatus status);
    Optional<IdCard> findByVerificationCode(String code);
    boolean existsByVerificationCode(String code);

    @Query(value = "select nextval('id_card_serial')", nativeQuery = true)
    long nextSerial();
}
