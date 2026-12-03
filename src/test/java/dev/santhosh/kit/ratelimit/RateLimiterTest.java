package dev.santhosh.kit.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private final AtomicLong now = new AtomicLong(0);

    // ---- fixed window ----

    @Test
    void fixedWindowAllowsUpToLimitThenRejects() {
        RateLimiter rl = new FixedWindowRateLimiter(3, 1000, now::get);
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        assertFalse(rl.tryAcquire("a"));
    }

    @Test
    void fixedWindowResetsAtNextWindow() {
        RateLimiter rl = new FixedWindowRateLimiter(2, 1000, now::get);
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        assertFalse(rl.tryAcquire("a"));
        now.set(1000);
        assertTrue(rl.tryAcquire("a"));
    }

    @Test
    void fixedWindowAllowsBurstAcrossBoundary() {
        // Known trade-off of fixed windows: 2 at t=999 and 2 more at t=1000.
        RateLimiter rl = new FixedWindowRateLimiter(2, 1000, now::get);
        now.set(999);
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        now.set(1000);
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
    }

    @Test
    void clientsAreIndependent() {
        RateLimiter rl = new FixedWindowRateLimiter(1, 1000, now::get);
        assertTrue(rl.tryAcquire("a"));
        assertFalse(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("b"));
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new FixedWindowRateLimiter(0, 1000));
        assertThrows(IllegalArgumentException.class, () -> new SlidingWindowLogRateLimiter(1, 0));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiter(1, 0));
    }

    // ---- sliding window log ----

    @Test
    void slidingWindowHasNoBoundaryBurst() {
        RateLimiter rl = new SlidingWindowLogRateLimiter(2, 1000, now::get);
        now.set(999);
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        now.set(1000);
        assertFalse(rl.tryAcquire("a"));
        now.set(1999);
        assertTrue(rl.tryAcquire("a"));
    }

    // ---- token bucket ----

    @Test
    void tokenBucketAllowsBurstThenRefills() {
        RateLimiter rl = new TokenBucketRateLimiter(3, 1.0, now::get); // 1 token per second
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        assertFalse(rl.tryAcquire("a"));
        now.set(1000);
        assertTrue(rl.tryAcquire("a"));
        assertFalse(rl.tryAcquire("a"));
    }

    @Test
    void tokenBucketKeepsUnusedTokensAndCapsAtCapacity() {
        RateLimiter rl = new TokenBucketRateLimiter(2, 1.0, now::get);
        assertTrue(rl.tryAcquire("a")); // 1 left
        now.set(10_000);                 // would add 10, capped at 2
        assertTrue(rl.tryAcquire("a"));
        assertTrue(rl.tryAcquire("a"));
        assertFalse(rl.tryAcquire("a"));
    }

    // ---- concurrency: never admit more than the limit ----

    @Test
    void fixedWindowIsThreadSafe() throws Exception {
        assertNeverOverAdmits(() -> new FixedWindowRateLimiter(100, 60_000, () -> 0L));
    }

    @Test
    void slidingWindowIsThreadSafe() throws Exception {
        assertNeverOverAdmits(() -> new SlidingWindowLogRateLimiter(100, 60_000, () -> 0L));
    }

    @Test
    void tokenBucketIsThreadSafe() throws Exception {
        assertNeverOverAdmits(() -> new TokenBucketRateLimiter(100, 0.001, () -> 0L));
    }

    private static void assertNeverOverAdmits(Supplier<RateLimiter> factory) throws Exception {
        RateLimiter rl = factory.get();
        int threads = 16;
        int attemptsPerThread = 1_000;
        AtomicInteger admitted = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < attemptsPerThread; i++) {
                    if (rl.tryAcquire("shared")) {
                        admitted.incrementAndGet();
                    }
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        assertEquals(100, admitted.get());
    }
}
