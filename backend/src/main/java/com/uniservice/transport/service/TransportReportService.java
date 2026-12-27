package com.uniservice.transport.service;

import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.*;
import com.uniservice.transport.repository.FuelPurchaseRepository;
import com.uniservice.transport.repository.MaintenanceRecordRepository;
import com.uniservice.transport.repository.TransportRequestRepository;
import com.uniservice.transport.repository.VehicleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

import static com.uniservice.transport.service.TransportNames.*;

/**
 * Fleet reports for a period: trips per unit and month, distance and fuel per vehicle (km per litre and fuel cost per
 * km), maintenance spend, and the vehicles that made no trip at all. Trips count by the day they left; distance by
 * completed trips; fuel and maintenance by the day they were bought or done.
 */
@Service
@RequiredArgsConstructor
public class TransportReportService {

    private final TransportRequestRepository requests;
    private final VehicleRepository vehicles;
    private final FuelPurchaseRepository fuel;
    private final MaintenanceRecordRepository maintenance;
    private final Clock clock;

    /** Distance, litres and cost worked into km per litre and cost per km; either is null when it cannot be worked out. */
    public record Efficiency(BigDecimal kmPerLitre, BigDecimal costPerKm) {}

    static Efficiency efficiency(long distanceKm, BigDecimal litres, BigDecimal cost) {
        BigDecimal kmPerLitre = litres.signum() > 0 && distanceKm > 0 ? BigDecimal.valueOf(distanceKm).divide(litres, 2, RoundingMode.HALF_UP) : null;
        BigDecimal costPerKm = distanceKm > 0 ? cost.divide(BigDecimal.valueOf(distanceKm), 2, RoundingMode.HALF_UP) : null;
        return new Efficiency(kmPerLitre, costPerKm);
    }

    @Transactional(readOnly = true)
    public Report report(LocalDate from, LocalDate to) {
        LocalDate start = from != null ? from : YearMonth.now(clock).minusMonths(5).atDay(1);
        LocalDate end = to != null ? to : YearMonth.now(clock).atEndOfMonth();
        if (end.isBefore(start)) throw new IllegalArgumentException("The end of the period cannot be before its start");

        List<TransportRequest> trips = requests.findByStatusInAndDepartAtGreaterThanEqualAndDepartAtLessThanOrderByDepartAtAsc(
                TransportService.GOING, start.atStartOfDay(), end.plusDays(1).atStartOfDay());

        Map<String, Long> byUnitMonth = new TreeMap<>();
        for (TransportRequest r : trips) {
            String unit = Optional.ofNullable(unitName(r.getStaffProfile())).orElse("No unit");
            byUnitMonth.merge(unit + "\u0000" + YearMonth.from(r.getDepartAt()), 1L, Long::sum);
        }
        List<UnitMonth> units = byUnitMonth.entrySet().stream().map(e -> {
            String[] k = e.getKey().split("\u0000");
            return new UnitMonth(k[0], k[1], e.getValue());
        }).sorted(Comparator.comparing(UnitMonth::month).thenComparing(UnitMonth::unitName, String.CASE_INSENSITIVE_ORDER)).toList();

        Map<Long, Long> tripCount = new HashMap<>(), distance = new HashMap<>();
        for (TransportRequest r : trips) {
            if (r.getVehicle() == null) continue;
            tripCount.merge(r.getVehicle().getId(), 1L, Long::sum);
            if (r.getStatus() == TransportStatus.COMPLETED && r.distanceKm() != null) distance.merge(r.getVehicle().getId(), (long) r.distanceKm(), Long::sum);
        }
        Map<Long, BigDecimal> litres = new HashMap<>(), fuelCost = new HashMap<>(), upkeep = new HashMap<>();
        for (FuelPurchase f : fuel.findByBoughtOnBetween(start, end)) {
            litres.merge(f.getVehicle().getId(), f.getLitres(), BigDecimal::add);
            fuelCost.merge(f.getVehicle().getId(), f.getAmount(), BigDecimal::add);
        }
        for (MaintenanceRecord m : maintenance.findByDoneOnBetween(start, end)) upkeep.merge(m.getVehicle().getId(), m.getCost(), BigDecimal::add);

        List<Vehicle> fleet = vehicles.findAllByOrderByPlateNumberAsc();
        List<VehicleUsage> usage = fleet.stream().map(v -> {
            long km = distance.getOrDefault(v.getId(), 0L);
            BigDecimal l = litres.getOrDefault(v.getId(), BigDecimal.ZERO);
            BigDecimal c = fuelCost.getOrDefault(v.getId(), BigDecimal.ZERO);
            Efficiency e = efficiency(km, l, c);
            return new VehicleUsage(v.getId(), v.getPlateNumber(), label(v), tripCount.getOrDefault(v.getId(), 0L), km, l, c,
                    e.kmPerLitre(), e.costPerKm(), upkeep.getOrDefault(v.getId(), BigDecimal.ZERO));
        }).toList();
        List<VehicleOption> idle = fleet.stream()
                .filter(v -> v.getStatus() != VehicleStatus.OUT_OF_SERVICE && !tripCount.containsKey(v.getId()))
                .map(TransportService::option).toList();
        return new Report(start, end, units, usage, idle);
    }

    /** The report as CSV: {@code vehicles} (distance and fuel per vehicle), {@code units} (trips per unit and month) or {@code idle}. */
    @Transactional(readOnly = true)
    public byte[] csv(String kind, LocalDate from, LocalDate to) {
        Report r = report(from, to);
        StringBuilder out = new StringBuilder();
        switch (kind == null ? "vehicles" : kind) {
            case "units" -> {
                out.append("Unit,Month,Trips\n");
                r.units().forEach(u -> row(out, u.unitName(), u.month(), u.trips()));
            }
            case "idle" -> {
                out.append("Plate number,Vehicle,Type,Seats,Status\n");
                r.idle().forEach(v -> row(out, v.plateNumber(), v.label(), v.type(), v.seats(), v.status()));
            }
            case "vehicles" -> {
                out.append("Plate number,Vehicle,Trips,Distance (km),Fuel (litres),Fuel cost,Km per litre,Fuel cost per km,Maintenance cost\n");
                r.vehicles().forEach(v -> row(out, v.plateNumber(), v.label(), v.trips(), v.distanceKm(), v.litres(), v.fuelCost(),
                        v.kmPerLitre(), v.costPerKm(), v.maintenanceCost()));
            }
            default -> throw new IllegalArgumentException("Unknown report: " + kind);
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void row(StringBuilder out, Object... cells) {
        StringJoiner j = new StringJoiner(",");
        for (Object c : cells) j.add(cell(c));
        out.append(j).append('\n');
    }

    static String cell(Object value) {
        if (value == null) return "";
        String s = value instanceof BigDecimal b ? b.toPlainString() : value.toString();
        // Keep spreadsheet formulas out of exported text.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !(value instanceof Number)) s = "'" + s;
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
