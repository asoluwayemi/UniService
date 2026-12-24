package com.uniservice.helpdesk.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Each night, closes helpdesk tickets whose reopen window has passed. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.helpdesk.auto-close-enabled", havingValue = "true", matchIfMissing = true)
public class HelpdeskAutoCloseJob {

    private final HelpdeskService helpdesk;

    @Scheduled(cron = "${app.helpdesk.auto-close-cron:0 15 1 * * *}", zone = "${app.attendance.zone:Africa/Lagos}")
    public void run() {
        try {
            int closed = helpdesk.autoClose();
            if (closed > 0) log.info("Closed {} resolved helpdesk ticket(s)", closed);
        } catch (RuntimeException e) {
            log.error("Helpdesk auto-close failed", e);
        }
    }
}
