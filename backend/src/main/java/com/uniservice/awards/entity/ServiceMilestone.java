package com.uniservice.awards.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** A length of service, in whole years, that the university celebrates with an award. */
@Entity
@Table(name = "long_service_milestones")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ServiceMilestone extends BaseEntity {
    @Column(nullable = false, unique = true) private int years;
}
