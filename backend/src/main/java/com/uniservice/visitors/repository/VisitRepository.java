package com.uniservice.visitors.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.visitors.entity.Visit;
import com.uniservice.visitors.entity.VisitStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface VisitRepository extends JpaRepository<Visit, Long> {
    boolean existsByVisitCode(String code);

    List<Visit> findByHostAndEndDateGreaterThanEqualOrderByVisitDateAscIdAsc(User host, LocalDate from);

    List<Visit> findTop100ByHostAndEndDateLessThanOrderByVisitDateDescIdDesc(User host, LocalDate before);

    List<Visit> findByHostAndStatus(User host, VisitStatus status);

    long countByStatus(VisitStatus status);

    @Query("select v from Visit v where v.visitDate <= :day and v.endDate >= :day")
    List<Visit> findCovering(@Param("day") LocalDate day);

    @Query("""
            select v from Visit v
            where v.visitCode = :code
               or lower(v.visitorName) like :name
               or (:digits <> '' and v.visitorPhone is not null and v.visitorPhone like :phone)
            order by v.visitDate desc, v.id desc""")
    List<Visit> search(@Param("code") String code, @Param("name") String name, @Param("digits") String digits,
                       @Param("phone") String phone, org.springframework.data.domain.Pageable page);

    @Modifying
    @Query("delete from Visit v where v.endDate < :cutoff")
    int deleteEndedBefore(@Param("cutoff") LocalDate cutoff);
}
