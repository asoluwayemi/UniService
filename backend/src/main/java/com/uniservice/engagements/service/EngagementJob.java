package com.uniservice.engagements.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each morning: ends engagements whose end date has passed, then sends the reminders for those ending soon. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.engagements.jobs-enabled", havingValue = "true", matchIfMissing = true)
public class EngagementJob {

    private final EngagementService engagements;

    @Scheduled(cron = "${app.engagements.cron:0 30 7 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int expired = engagements.expireEnded();
            if (expired > 0) log.info("Ended {} temporary engagement(s)", expired);
        } catch (RuntimeException e) {
            log.error("Ending temporary engagements failed", e);
        }
        try {
            int sent = engagements.sendReminders();
            if (sent > 0) log.info("Sent {} engagement end reminder(s)", sent);
        } catch (RuntimeException e) {
            log.error("Engagement reminders failed", e);
        }
    }
}
