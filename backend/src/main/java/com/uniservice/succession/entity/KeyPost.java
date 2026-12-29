package com.uniservice.succession.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

/** A post the university cannot leave empty, such as the Registrar, the Bursar, a Dean or a head of department. */
@Entity
@Table(name = "succession_key_posts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class KeyPost extends BaseEntity {
    @Column(nullable = false, length = 150) private String title;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "establishment_post_id") private EstablishmentPost establishmentPost;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "incumbent_staff_id") private StaffProfile incumbent;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) @Builder.Default private Criticality criticality = Criticality.HIGH;
    @Column(nullable = false) @Builder.Default private boolean active = true;
    @Column(length = 1000) private String notes;
}
