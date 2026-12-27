package com.uniservice.cooperative.repository;

import com.uniservice.cooperative.entity.CooperativeMembership;
import com.uniservice.cooperative.entity.EntryType;
import com.uniservice.cooperative.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {
    List<LedgerEntry> findByMembershipOrderByEntryDateAscIdAsc(CooperativeMembership membership);
    boolean existsByMembershipAndEntryTypeAndPeriod(CooperativeMembership membership, EntryType type, String period);
    boolean existsByMembershipAndEntryType(CooperativeMembership membership, EntryType type);
    List<LedgerEntry> findByPeriodOrderByIdAsc(String period);
}
