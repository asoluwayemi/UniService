package com.uniservice.visitors.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalTime;

/** Visitor settings under {@code app.visitors.*}. */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.visitors")
public class VisitorProperties {

    /** Visits whose last day is older than this many months are deleted, with their entries and photos. */
    private int retentionMonths = 12;

    /** Visitors still checked in after this time of day (or from an earlier day) are shown as overstaying. */
    private LocalTime closingTime = LocalTime.of(18, 0);

    /** The longest date range one registration may cover. */
    private int maxRangeDays = 90;
}
