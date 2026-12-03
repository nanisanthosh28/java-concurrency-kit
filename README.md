# java-concurrency-kit

Small, dependency-free, thread-safe building blocks for backend services in Java 17, each with tests that check correctness under concurrency.

| Component | What it does | Key idea |
|---|---|---|
| `FixedWindowRateLimiter` | N requests per client per fixed window | O(1) counter per client; bursty at window edges |
| `SlidingWindowLogRateLimiter` | N requests per client in any rolling window | Exact, keeps timestamps of accepted requests |
| `TokenBucketRateLimiter` | Bursts up to capacity, steady long-run rate | Lazy refill: `min(capacity, tokens + elapsed × rate)` |
| `LruCache` | Fixed-capacity least-recently-used cache | Hash map + doubly linked list, O(1) get/put |
| `TtlCache` | Entries expire after a time-to-live | Lazy expiry on read, `remove(key, entry)` to avoid races |
| `Memoizer` | Compute each input once, even under contention | Cache the *future*, not the value |

## Design notes

**Per-key locking, not a global lock.** The rate limiters keep one state object per client in a `ConcurrentHashMap` and synchronize only on that object. Different clients never contend, and the check-then-act for one client is atomic, so a limiter can never admit more than its limit (the tests hammer one key from 16 threads to prove it).

**Injectable clocks.** Everything time-based takes a `LongSupplier` clock (package-private constructor), so tests are deterministic with no `Thread.sleep`.

**Choosing a rate limiter.**

| | Memory per client | Accuracy | Bursts |
|---|---|---|---|
| Fixed window | O(1) | Approximate | Up to 2× at window boundaries |
| Sliding window log | O(limit) | Exact | None |
| Token bucket | O(1) | Exact average rate | Up to `capacity` by design |

In a distributed setup the same logic moves to a shared store (for example a Redis counter with expiry for fixed windows, or a Lua script for token buckets) so every instance sees the same counts.

**Memoizer and the thundering herd.** Caching values with `computeIfAbsent` either blocks the whole bin while computing or lets callers compute duplicates. Caching a `CompletableFuture` with `putIfAbsent` means the first caller computes and everyone else waits on the same future; failed futures are evicted so the next call retries.

## Usage

```java
RateLimiter limiter = new TokenBucketRateLimiter(10, 5.0); // burst of 10, 5 req/s sustained
if (!limiter.tryAcquire(clientId)) {
    return tooManyRequests();
}

LruCache<String, User> users = new LruCache<>(10_000);
users.put(id, user);
users.get(id).ifPresent(this::render);

Memoizer<String, Config> configs = new Memoizer<>(this::loadConfig);
Config c = configs.get("tenant-42"); // loaded once, shared by concurrent callers
```

## Build and test

```bash
mvn test
```

Requires Java 17+. CI runs the tests on every push (see `.github/workflows/ci.yml`).

## License

MIT
