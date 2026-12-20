package com.uniservice.travel.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Embeddable
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class TravelCostLine {
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private CostCategory category;
    @Column(length = 200) private String description;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
}
