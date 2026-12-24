package com.uniservice.retirement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each morning, tells staff and their heads about retirements 12, 6 and 3 months away (each milestone once). */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.retirement.notices-enabled", havingValue = "true", matchIfMissing = true)
public class RetirementNoticeJob {

    private final RetirementService retirement;

    @Scheduled(cron = "${app.retirement.notice-cron:0 20 7 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int told = retirement.sendMilestoneNotices();
            if (told > 0) log.info("Sent retirement notices to {} staff member(s)", told);
        } catch (RuntimeException e) {
            log.error("Retirement notices failed", e);
        }
    }
}
