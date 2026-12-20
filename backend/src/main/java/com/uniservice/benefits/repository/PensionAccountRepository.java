package com.uniservice.benefits.repository;

import com.uniservice.benefits.entity.PensionAccount;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PensionAccountRepository extends JpaRepository<PensionAccount, Long> {
    Optional<PensionAccount> findByStaffProfile(StaffProfile staffProfile);
}
