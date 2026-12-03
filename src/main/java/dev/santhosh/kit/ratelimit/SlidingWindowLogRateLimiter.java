package dev.santhosh.kit.ratelimit;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Allows at most {@code limit} requests per client in any rolling window of {@code windowMillis}.
 *
 * <p>Exact (no edge bursts) at the cost of O(limit) memory per client: it keeps the timestamps of
 * accepted requests and evicts those older than the window before each decision.
 */
public final class SlidingWindowLogRateLimiter implements RateLimiter {

    private final int limit;
    private final long windowMillis;
    private final LongSupplier clock;
    private final Map<String, Deque<Long>> logs = new ConcurrentHashMap<>();

    public SlidingWindowLogRateLimiter(int limit, long windowMillis) {
        this(limit, windowMillis, System::currentTimeMillis);
    }

    SlidingWindowLogRateLimiter(int limit, long windowMillis, LongSupplier clock) {
        if (limit <= 0 || windowMillis <= 0) {
            throw new IllegalArgumentException("limit and windowMillis must be positive");
        }
        this.limit = limit;
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    @Override
    public boolean tryAcquire(String clientId) {
        Deque<Long> log = logs.computeIfAbsent(clientId, id -> new ArrayDeque<>());
        long now = clock.getAsLong();
        synchronized (log) {
            while (!log.isEmpty() && log.peekFirst() <= now - windowMillis) {
                log.pollFirst();
            }
            if (log.size() < limit) {
                log.addLast(now);
                return true;
            }
            return false;
        }
    }
}
