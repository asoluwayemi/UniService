package com.uniservice.declarations.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each morning, announces declaration periods whose start date has come and reminds staff before the deadline. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.declarations.notices-enabled", havingValue = "true", matchIfMissing = true)
public class DeclarationNoticeJob {

    private final DeclarationService declarations;

    @Scheduled(cron = "${app.declarations.notice-cron:0 25 7 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int sent = declarations.sendNotices();
            if (sent > 0) log.info("Sent {} declaration notice(s)", sent);
        } catch (RuntimeException e) {
            log.error("Declaration notices failed", e);
        }
    }
}
