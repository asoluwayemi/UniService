package com.uniservice.transport.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Fuel bought on a trip, with its receipt. */
@Entity
@Table(name = "transport_fuel_purchases")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FuelPurchase extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "request_id") private TransportRequest request;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "vehicle_id") private Vehicle vehicle;
    @Column(name = "bought_on", nullable = false) private LocalDate boughtOn;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal litres;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "receipt_id") private StoredDocument receipt;
    @Column(name = "recorded_by", nullable = false) private String recordedBy;
}
