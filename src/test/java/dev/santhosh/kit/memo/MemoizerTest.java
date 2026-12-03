package dev.santhosh.kit.memo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class MemoizerTest {

    @Test
    void computesEachKeyOnce() {
        AtomicInteger calls = new AtomicInteger();
        Memoizer<Integer, Integer> m = new Memoizer<>(x -> {
            calls.incrementAndGet();
            return x * x;
        });
        assertEquals(9, m.get(3));
        assertEquals(9, m.get(3));
        assertEquals(16, m.get(4));
        assertEquals(2, calls.get());
    }

    @Test
    void concurrentCallersShareOneComputation() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch release = new CountDownLatch(1);
        Memoizer<String, String> m = new Memoizer<>(k -> {
            calls.incrementAndGet();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return k.toUpperCase();
        });
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            results.add(pool.submit(() -> m.get("x")));
        }
        Thread.sleep(100);   // let all callers pile up on the same key
        release.countDown();
        for (Future<String> f : results) {
            assertEquals("X", f.get(5, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(1, calls.get());
    }

    @Test
    void failedComputationIsRetried() {
        AtomicInteger calls = new AtomicInteger();
        Memoizer<String, String> m = new Memoizer<>(k -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("transient");
            }
            return "ok";
        });
        assertThrows(IllegalStateException.class, () -> m.get("k"));
        assertEquals("ok", m.get("k"));
        assertEquals(2, calls.get());
    }
}
