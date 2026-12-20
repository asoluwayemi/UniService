package com.uniservice.payroll.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "pay_components")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PayComponent extends BaseEntity {
    @Column(nullable = false, unique = true, length = 100) private String name;
    @Enumerated(EnumType.STRING) @Column(name = "component_type", nullable = false, length = 20) private ComponentType componentType;
    @Enumerated(EnumType.STRING) @Column(name = "calc_mode", nullable = false, length = 20) private CalcMode calcMode;
    @Column(nullable = false, precision = 14, scale = 4) private BigDecimal value;
    @Column(nullable = false) @Builder.Default private boolean active = true;
}
