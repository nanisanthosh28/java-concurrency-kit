package dev.santhosh.kit.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class CacheTest {

    // ---- LRU ----

    @Test
    void lruEvictsLeastRecentlyUsed() {
        LruCache<String, Integer> c = new LruCache<>(2);
        c.put("a", 1);
        c.put("b", 2);
        c.get("a");          // a is now most recent
        c.put("c", 3);       // evicts b
        assertEquals(Optional.of(1), c.get("a"));
        assertEquals(Optional.empty(), c.get("b"));
        assertEquals(Optional.of(3), c.get("c"));
    }

    @Test
    void lruUpdateRefreshesRecency() {
        LruCache<String, Integer> c = new LruCache<>(2);
        c.put("a", 1);
        c.put("b", 2);
        c.put("a", 10);      // update makes a most recent
        c.put("c", 3);       // evicts b
        assertEquals(Optional.of(10), c.get("a"));
        assertEquals(Optional.empty(), c.get("b"));
        assertEquals(2, c.size());
    }

    @Test
    void lruStaysWithinCapacityUnderConcurrency() throws Exception {
        LruCache<Integer, Integer> c = new LruCache<>(50);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        for (int t = 0; t < 8; t++) {
            int base = t * 10_000;
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < 5_000; i++) {
                    c.put(base + i, i);
                    c.get(base + i / 2);
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        assertEquals(50, c.size());
    }

    // ---- TTL ----

    @Test
    void ttlEntryExpires() {
        AtomicLong now = new AtomicLong(0);
        TtlCache<String, String> c = new TtlCache<>(100, now::get);
        c.put("k", "v");
        now.set(99);
        assertEquals(Optional.of("v"), c.get("k"));
        now.set(100);
        assertEquals(Optional.empty(), c.get("k"));
        assertEquals(0, c.size());   // removed lazily on read
    }

    @Test
    void ttlRewriteExtendsLifetime() {
        AtomicLong now = new AtomicLong(0);
        TtlCache<String, String> c = new TtlCache<>(100, now::get);
        c.put("k", "v1");
        now.set(90);
        c.put("k", "v2");
        now.set(150);
        assertEquals(Optional.of("v2"), c.get("k"));
    }

    @Test
    void purgeRemovesOnlyExpired() {
        AtomicLong now = new AtomicLong(0);
        TtlCache<String, Integer> c = new TtlCache<>(100, now::get);
        c.put("old", 1);
        now.set(60);
        c.put("new", 2);
        now.set(120);
        assertEquals(1, c.purgeExpired());
        assertEquals(Optional.of(2), c.get("new"));
    }
}
