package com.uniservice.transport.repository;

import com.uniservice.transport.entity.FuelPurchase;
import com.uniservice.transport.entity.TransportRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface FuelPurchaseRepository extends JpaRepository<FuelPurchase, Long> {
    List<FuelPurchase> findByRequestOrderByBoughtOnAscIdAsc(TransportRequest request);
    List<FuelPurchase> findByRequestInOrderByBoughtOnAscIdAsc(List<TransportRequest> requests);
    List<FuelPurchase> findByBoughtOnBetween(LocalDate from, LocalDate to);
}
