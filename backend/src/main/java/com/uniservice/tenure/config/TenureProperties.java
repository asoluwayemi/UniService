package com.uniservice.tenure.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Appointment rules: two years' probation before confirmation of appointment, and how far ahead contract ends,
 * probation ends and retirements are listed. The retirement rule itself is set under {@code app.retirement.*}
 * (see {@link com.uniservice.retirement.config.RetirementProperties}).
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.tenure")
public class TenureProperties {
    private int probationMonths = 24;
    /** How far ahead retirements without an exit case are counted on HR's dashboard. */
    private int retirementNoticeMonths = 12;
    private int contractNoticeDays = 90;
    private int probationNoticeDays = 60;
    /** Send the advance notices from a daily job. */
    private boolean noticesEnabled = true;
}
