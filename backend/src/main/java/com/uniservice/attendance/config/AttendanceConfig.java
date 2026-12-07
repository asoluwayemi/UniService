package com.uniservice.attendance.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class AttendanceConfig {
    /** Attendance is measured in the institution's local time zone, not the server's. */
    @Bean
    Clock attendanceClock(@Value("${app.attendance.zone:Africa/Lagos}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
