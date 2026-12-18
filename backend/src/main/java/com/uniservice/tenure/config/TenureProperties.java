package com.uniservice.tenure.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Service rules. Defaults follow the Nigerian public service and university practice: retirement at 65, or 70 for
 * professors, or after 35 years of pensionable service, whichever comes first; two years' probation before
 * confirmation of appointment.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.tenure")
public class TenureProperties {
    private int retirementAge = 65;
    private int professorRetirementAge = 70;
    private int maxServiceYears = 35;
    private int probationMonths = 24;
    /** How far ahead staff and HR are told about a coming retirement. */
    private int retirementNoticeMonths = 12;
    private int contractNoticeDays = 90;
    private int probationNoticeDays = 60;
    /** Send the advance notices from a daily job. */
    private boolean noticesEnabled = true;
}
