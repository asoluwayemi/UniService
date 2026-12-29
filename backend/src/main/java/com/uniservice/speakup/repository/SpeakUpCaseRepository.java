package com.uniservice.speakup.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.speakup.entity.SpeakUpCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SpeakUpCaseRepository extends JpaRepository<SpeakUpCase, Long> {

    Optional<SpeakUpCase> findByReference(String reference);

    boolean existsByReference(String reference);

    @Query("select c from SpeakUpCase c where c.reporter = :reporter order by c.id desc")
    List<SpeakUpCase> reportedBy(@Param("reporter") User reporter);

    @Query("select c from SpeakUpCase c where c.handler = :handler order by c.id desc")
    List<SpeakUpCase> handledBy(@Param("handler") User handler);

    /** Unassigned cases, leaving out any the viewer reported or is named in. */
    @Query("select c from SpeakUpCase c where c.handler is null "
            + "and (c.reporter is null or c.reporter <> :viewer) "
            + "and :viewer not member of c.namedPeople "
            + "order by c.id")
    List<SpeakUpCase> unassignedFor(@Param("viewer") User viewer);

    @Query("select count(c) from SpeakUpCase c where c.handler = :handler and c.awaitingHandler = true "
            + "and c.status not in (com.uniservice.speakup.entity.SpeakUpStatus.RESOLVED, com.uniservice.speakup.entity.SpeakUpStatus.DISMISSED)")
    long countAwaiting(@Param("handler") User handler);

    @Query("select distinct u from User u join u.roles r join r.permissions p where p.name = :permission and u.enabled = true "
            + "order by u.firstName, u.lastName")
    List<User> usersWithPermission(@Param("permission") String permission);
}
