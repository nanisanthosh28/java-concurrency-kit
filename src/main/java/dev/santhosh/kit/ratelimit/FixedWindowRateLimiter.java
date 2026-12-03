package dev.santhosh.kit.ratelimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Allows up to {@code limit} requests per client in each fixed window of {@code windowMillis}.
 *
 * <p>Cheap (O(1) time, one counter per client) but bursty at window edges: a client can send
 * {@code limit} requests at the end of one window and {@code limit} more at the start of the next.
 * Use {@link SlidingWindowLogRateLimiter} or {@link TokenBucketRateLimiter} when that matters.
 *
 * <p>Concurrency: the map lookup is lock-free; the check-and-increment for a single client happens
 * under that client's own monitor, so different clients never contend with each other.
 */
public final class FixedWindowRateLimiter implements RateLimiter {

    private final int limit;
    private final long windowMillis;
    private final LongSupplier clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public FixedWindowRateLimiter(int limit, long windowMillis) {
        this(limit, windowMillis, System::currentTimeMillis);
    }

    /** Package-private constructor so tests can drive time deterministically. */
    FixedWindowRateLimiter(int limit, long windowMillis, LongSupplier clock) {
        if (limit <= 0 || windowMillis <= 0) {
            throw new IllegalArgumentException("limit and windowMillis must be positive");
        }
        this.limit = limit;
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    @Override
    public boolean tryAcquire(String clientId) {
        Window w = windows.computeIfAbsent(clientId, id -> new Window());
        long windowId = Math.floorDiv(clock.getAsLong(), windowMillis);
        synchronized (w) {
            if (w.id != windowId) {
                w.id = windowId;
                w.count = 0;
            }
            if (w.count < limit) {
                w.count++;
                return true;
            }
            return false;
        }
    }

    private static final class Window {
        long id = Long.MIN_VALUE;
        int count;
    }
}
