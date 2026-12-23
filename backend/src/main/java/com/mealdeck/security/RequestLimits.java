package com.mealdeck.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Counts attempts per key ("wrong passwords for this account from this
 * visitor") over a fixed window. In memory only: a restart forgets them,
 * which is fine for slowing someone down, and nothing about who visited is
 * stored. nginx limits the overall request rate before this. */
@Component
public class RequestLimits {

    private record Count(int used, Instant until) {
    }

    private final Map<String, Count> counts = new ConcurrentHashMap<>();
    private final Clock clock;

    public RequestLimits(Clock clock) {
        this.clock = clock;
    }

    public boolean usedUp(String key, int max) {
        Count count = counts.get(key);
        return count != null && count.until().isAfter(clock.instant()) && count.used() >= max;
    }

    /** Adds one. The window starts at the first attempt. */
    public void count(String key, Duration window) {
        Instant now = clock.instant();
        counts.compute(key, (k, old) -> old == null || !old.until().isAfter(now)
                ? new Count(1, now.plus(window)) : new Count(old.used() + 1, old.until()));
    }

    public void forget(String key) {
        counts.remove(key);
    }

    @Scheduled(fixedDelayString = "PT10M")
    public void dropExpired() {
        Instant now = clock.instant();
        counts.values().removeIf(count -> !count.until().isAfter(now));
    }

    public void clear() {
        counts.clear();
    }
}
