package com.uniservice.tenure.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each morning, tells staff and HR about retirements, contract ends and probation ends coming up. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.tenure.notices-enabled", havingValue = "true", matchIfMissing = true)
public class TenureNoticeJob {

    private final TenureService tenure;

    @Scheduled(cron = "${app.tenure.notice-cron:0 0 7 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int sent = tenure.sendNotices();
            if (sent > 0) log.info("Sent {} tenure notice(s)", sent);
        } catch (RuntimeException e) {
            log.error("Tenure notices failed", e);
        }
    }
}
