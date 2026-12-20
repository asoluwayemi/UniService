package com.uniservice.auth.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts requests per key (for example a client address) in a sliding time window, in memory. Good enough for one
 * server: the counts reset on restart and are not shared between instances.
 */
public class SlidingWindowRateLimiter {

    /** Past this many tracked keys, idle ones are dropped so memory stays bounded. */
    private static final int PRUNE_THRESHOLD = 10_000;

    private final int limit;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public SlidingWindowRateLimiter(int limit, Duration window, Clock clock) {
        this.limit = limit;
        this.window = window;
        this.clock = clock;
    }

    /**
     * Records a request for {@code key}. Returns 0 if it is allowed, otherwise how many seconds until another request
     * would be allowed (the request is not counted then).
     */
    public long tryAcquire(String key) {
        long now = clock.millis();
        long windowStart = now - window.toMillis();
        if (hits.size() > PRUNE_THRESHOLD) {
            prune(windowStart);
        }
        Deque<Long> times = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst() <= windowStart) {
                times.pollFirst();
            }
            if (times.size() >= limit) {
                long retryMillis = times.peekFirst() + window.toMillis() - now;
                return Math.max(1, (retryMillis + 999) / 1000);
            }
            times.addLast(now);
            return 0;
        }
    }

    private void prune(long windowStart) {
        hits.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().isEmpty() || e.getValue().peekLast() <= windowStart;
            }
        });
    }
}
