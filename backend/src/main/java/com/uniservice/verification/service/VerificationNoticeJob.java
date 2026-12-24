package com.uniservice.verification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each morning, announces verification exercises whose start date has come and reminds staff 3 days before they close. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.verification.notices-enabled", havingValue = "true", matchIfMissing = true)
public class VerificationNoticeJob {

    private final VerificationService verification;

    @Scheduled(cron = "${app.verification.notice-cron:0 15 7 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int sent = verification.sendNotices();
            if (sent > 0) log.info("Sent {} verification notice(s)", sent);
        } catch (RuntimeException e) {
            log.error("Verification notices failed", e);
        }
    }
}
