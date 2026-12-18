package com.uniservice.establishment.repository;

import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.org.entity.OrgUnit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EstablishmentPostRepository extends JpaRepository<EstablishmentPost, Long> {
    Optional<EstablishmentPost> findByOrgUnitAndDesignationIgnoreCase(OrgUnit orgUnit, String designation);
}
