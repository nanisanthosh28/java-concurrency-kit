package dev.santhosh.kit.memo;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Caches the results of an expensive function so each distinct input is computed at most once,
 * even when many threads ask for the same input at the same time.
 *
 * <p>The trick is to cache the <em>future</em>, not the value: the first caller installs a future
 * with {@code putIfAbsent} and runs the computation; every concurrent caller for the same key waits
 * on that same future instead of starting a duplicate computation. If the computation fails, the
 * future is removed so a later call can retry.
 */
public final class Memoizer<K, V> {

    private final Function<K, V> compute;
    private final Map<K, CompletableFuture<V>> cache = new ConcurrentHashMap<>();

    public Memoizer(Function<K, V> compute) {
        this.compute = compute;
    }

    public V get(K key) {
        CompletableFuture<V> f = cache.get(key);
        if (f == null) {
            CompletableFuture<V> mine = new CompletableFuture<>();
            f = cache.putIfAbsent(key, mine);
            if (f == null) {
                f = mine;
                try {
                    mine.complete(compute.apply(key));
                } catch (RuntimeException e) {
                    cache.remove(key, mine);
                    mine.completeExceptionally(e);
                }
            }
        }
        try {
            return f.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw e;
        }
    }
}
