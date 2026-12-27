package com.uniservice.visitors.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each night, deletes visitor records older than {@code app.visitors.retention-months} (privacy). */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.visitors.retention-enabled", havingValue = "true", matchIfMissing = true)
public class VisitorRetentionJob {

    private final VisitorService visitors;

    @Scheduled(cron = "${app.visitors.retention-cron:0 40 2 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int deleted = visitors.purgeExpired();
            if (deleted > 0) log.info("Deleted {} visitor record(s) past the retention period", deleted);
        } catch (RuntimeException e) {
            log.error("Visitor retention clean-up failed", e);
        }
    }
}
