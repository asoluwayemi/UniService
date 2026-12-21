package com.uniservice.committees.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A seat on a committee for a term; current while not ended and the term has not run out. */
@Entity
@Table(name = "committee_members")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CommitteeMember extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "committee_id") private Committee committee;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private MemberRole role;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private MembershipBasis basis;
    @Column(name = "term_start", nullable = false) private LocalDate termStart;
    @Column(name = "term_end") private LocalDate termEnd;
    @Column(name = "ended_on") private LocalDate endedOn;

    public boolean isCurrentOn(LocalDate day) {
        return endedOn == null && !termStart.isAfter(day) && (termEnd == null || !termEnd.isBefore(day));
    }
}
