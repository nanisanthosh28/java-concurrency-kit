package dev.santhosh.kit.ratelimit;

/**
 * Decides whether a request from a given client may proceed right now.
 * Implementations are thread-safe and keep independent state per client key.
 */
public interface RateLimiter {

    /** Returns true and records the request if the client is within its limit; false otherwise. */
    boolean tryAcquire(String clientId);
}
