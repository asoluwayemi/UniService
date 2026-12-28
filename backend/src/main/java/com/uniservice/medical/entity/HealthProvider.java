package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** An accredited hospital, clinic or other provider staff can choose as their primary provider. */
@Entity
@Table(name = "health_providers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HealthProvider extends BaseEntity {
    @Column(nullable = false, length = 200) private String name;
    @Enumerated(EnumType.STRING) @Column(name = "provider_type", nullable = false, length = 20) private ProviderType providerType;
    @Column(length = 500) private String address;
    @Column(length = 100) private String city;
    @Column(length = 50) private String phone;
    @Column(name = "accreditation_code", length = 100) private String accreditationCode;
    @Column(nullable = false) @Builder.Default private boolean active = true;
}
