package dev.santhosh.kit.cache;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Thread-safe key-value cache where each entry expires {@code ttlMillis} after it was written.
 *
 * <p>Expiry is lazy: an expired entry is treated as absent and removed when it is next read, and
 * {@link #purgeExpired()} can be called periodically to reclaim memory for keys nobody reads again.
 * Removal uses {@code remove(key, entry)} so a concurrent fresh write is never deleted by mistake.
 */
public final class TtlCache<K, V> {

    private final long ttlMillis;
    private final LongSupplier clock;
    private final Map<K, Entry<V>> map = new ConcurrentHashMap<>();

    public TtlCache(long ttlMillis) {
        this(ttlMillis, System::currentTimeMillis);
    }

    TtlCache(long ttlMillis, LongSupplier clock) {
        if (ttlMillis <= 0) {
            throw new IllegalArgumentException("ttlMillis must be positive");
        }
        this.ttlMillis = ttlMillis;
        this.clock = clock;
    }

    public void put(K key, V value) {
        map.put(key, new Entry<>(value, clock.getAsLong() + ttlMillis));
    }

    public Optional<V> get(K key) {
        Entry<V> e = map.get(key);
        if (e == null) {
            return Optional.empty();
        }
        if (e.expiresAt <= clock.getAsLong()) {
            map.remove(key, e);
            return Optional.empty();
        }
        return Optional.of(e.value);
    }

    /** Removes every expired entry; returns how many were removed. */
    public int purgeExpired() {
        long now = clock.getAsLong();
        int[] removed = {0};
        map.forEach((k, e) -> {
            if (e.expiresAt <= now && map.remove(k, e)) {
                removed[0]++;
            }
        });
        return removed[0];
    }

    public int size() {
        return map.size();
    }

    private record Entry<V>(V value, long expiresAt) {
    }
}
