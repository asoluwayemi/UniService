package com.uniservice.visitors.repository;

import com.uniservice.visitors.entity.Visit;
import com.uniservice.visitors.entity.VisitEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface VisitEntryRepository extends JpaRepository<VisitEntry, Long> {
    List<VisitEntry> findByVisitOrderByCheckedInAtAsc(Visit visit);

    List<VisitEntry> findByVisitInOrderByCheckedInAtAsc(Collection<Visit> visits);

    Optional<VisitEntry> findFirstByVisitAndCheckedOutAtIsNull(Visit visit);

    long countByVisit(Visit visit);

    @Query("select e from VisitEntry e join fetch e.visit where e.checkedOutAt is null order by e.checkedInAt asc")
    List<VisitEntry> findOnSite();

    @Query("select e from VisitEntry e join fetch e.visit where e.checkedInAt >= :from and e.checkedInAt < :to order by e.checkedInAt asc")
    List<VisitEntry> findCheckedInBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Modifying
    @Query("delete from VisitEntry e where e.visit.id in (select v.id from Visit v where v.endDate < :cutoff)")
    int deleteForVisitsEndedBefore(@Param("cutoff") LocalDate cutoff);
}
