package dev.santhosh.kit.cache;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Fixed-capacity least-recently-used cache with O(1) get and put.
 *
 * <p>Built from a hash map plus a doubly linked list (most recent at the head) rather than
 * {@code LinkedHashMap}, to show the mechanics. A single lock guards both structures because every
 * operation, including a read, reorders the list.
 */
public final class LruCache<K, V> {

    private final int capacity;
    private final Map<K, Node<K, V>> index = new HashMap<>();
    private final Node<K, V> head = new Node<>(null, null); // sentinel: most recently used side
    private final Node<K, V> tail = new Node<>(null, null); // sentinel: least recently used side
    private final ReentrantLock lock = new ReentrantLock();

    public LruCache(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
        head.next = tail;
        tail.prev = head;
    }

    public Optional<V> get(K key) {
        lock.lock();
        try {
            Node<K, V> n = index.get(key);
            if (n == null) {
                return Optional.empty();
            }
            moveToFront(n);
            return Optional.of(n.value);
        } finally {
            lock.unlock();
        }
    }

    public void put(K key, V value) {
        lock.lock();
        try {
            Node<K, V> n = index.get(key);
            if (n != null) {
                n.value = value;
                moveToFront(n);
                return;
            }
            if (index.size() == capacity) {
                Node<K, V> lru = tail.prev;
                unlink(lru);
                index.remove(lru.key);
            }
            n = new Node<>(key, value);
            index.put(key, n);
            linkFront(n);
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return index.size();
        } finally {
            lock.unlock();
        }
    }

    private void moveToFront(Node<K, V> n) {
        unlink(n);
        linkFront(n);
    }

    private void linkFront(Node<K, V> n) {
        n.next = head.next;
        n.prev = head;
        head.next.prev = n;
        head.next = n;
    }

    private static <K, V> void unlink(Node<K, V> n) {
        n.prev.next = n.next;
        n.next.prev = n.prev;
    }

    private static final class Node<K, V> {
        final K key;
        V value;
        Node<K, V> prev;
        Node<K, V> next;

        Node(K key, V value) {
            this.key = key;
            this.value = value;
        }
    }
}
