package com.uniservice.calendar.repository;

import com.uniservice.calendar.entity.PublicHoliday;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface PublicHolidayRepository extends JpaRepository<PublicHoliday, Long> {

    @EntityGraph(attributePaths = "units")
    List<PublicHoliday> findByHolidayDateBetweenOrderByHolidayDateAsc(LocalDate from, LocalDate to);

    boolean existsByHolidayDateAndNameIgnoreCase(LocalDate date, String name);
}
