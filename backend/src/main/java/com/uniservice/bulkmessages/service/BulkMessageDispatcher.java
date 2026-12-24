package com.uniservice.bulkmessages.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sends bulk messages on one background thread, so a request never waits for email or SMS. It wakes when HR sends
 * or retries a message and once a minute (for scheduled messages, and to pick up anything left over after a restart).
 */
@Slf4j
@Component
public class BulkMessageDispatcher {

    private final BulkMessageWorker worker;
    private final int batchSize;
    private final long pauseMillis;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean again = new AtomicBoolean(false);
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bulk-messages");
        t.setDaemon(true);
        return t;
    });

    public BulkMessageDispatcher(BulkMessageWorker worker,
                                 @Value("${app.bulk-messages.batch-size:25}") int batchSize,
                                 @Value("${app.bulk-messages.pause-ms:500}") long pauseMillis) {
        this.worker = worker;
        this.batchSize = Math.max(1, batchSize);
        this.pauseMillis = Math.max(0, pauseMillis);
    }

    /** Starts a sending run in the background, or asks the current run to look again when it ends. Returns at once. */
    public void kick() {
        again.set(true);
        if (running.compareAndSet(false, true)) executor.submit(this::drain);
    }

    @Scheduled(fixedDelayString = "${app.bulk-messages.poll-ms:60000}", initialDelayString = "${app.bulk-messages.poll-ms:60000}")
    public void tick() {
        kick();
    }

    private void drain() {
        try {
            while (again.getAndSet(false)) runOnce();
        } catch (RuntimeException e) {
            log.error("Bulk message sending run failed; it will try again", e);
        } finally {
            running.set(false);
            if (again.get() && running.compareAndSet(false, true)) executor.submit(this::drain);
        }
    }

    /** Sends everything that is due now, a batch at a time. */
    void runOnce() {
        for (Long id : worker.dueMessageIds()) {
            try {
                worker.prepare(id);
                while (worker.sendBatch(id, batchSize) > 0) pause();
                worker.finishIfDone(id);
            } catch (RuntimeException e) {
                log.error("Sending bulk message {} stopped; it will be picked up again", id, e);
            }
        }
    }

    private void pause() {
        if (pauseMillis == 0) return;
        try {
            Thread.sleep(pauseMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
