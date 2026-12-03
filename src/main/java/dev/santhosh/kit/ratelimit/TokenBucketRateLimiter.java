package dev.santhosh.kit.ratelimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Classic token bucket: each client has a bucket of up to {@code capacity} tokens that refills
 * continuously at {@code tokensPerSecond}. A request spends one token.
 *
 * <p>Allows short bursts up to {@code capacity} while enforcing a long-run average rate. Refill is
 * computed lazily on each call (no background thread), and existing tokens are preserved:
 * {@code tokens = min(capacity, tokens + elapsed * rate)}.
 */
public final class TokenBucketRateLimiter implements RateLimiter {

    private final double capacity;
    private final double tokensPerMilli;
    private final LongSupplier clock;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int capacity, double tokensPerSecond) {
        this(capacity, tokensPerSecond, System::currentTimeMillis);
    }

    TokenBucketRateLimiter(int capacity, double tokensPerSecond, LongSupplier clock) {
        if (capacity <= 0 || tokensPerSecond <= 0) {
            throw new IllegalArgumentException("capacity and tokensPerSecond must be positive");
        }
        this.capacity = capacity;
        this.tokensPerMilli = tokensPerSecond / 1000.0;
        this.clock = clock;
    }

    @Override
    public boolean tryAcquire(String clientId) {
        long now = clock.getAsLong();
        Bucket b = buckets.computeIfAbsent(clientId, id -> new Bucket(capacity, now));
        synchronized (b) {
            long elapsed = Math.max(0, now - b.lastRefill);
            b.tokens = Math.min(capacity, b.tokens + elapsed * tokensPerMilli);
            b.lastRefill = now;
            if (b.tokens >= 1.0) {
                b.tokens -= 1.0;
                return true;
            }
            return false;
        }
    }

    private static final class Bucket {
        double tokens;
        long lastRefill;

        Bucket(double tokens, long lastRefill) {
            this.tokens = tokens;
            this.lastRefill = lastRefill;
        }
    }
}
