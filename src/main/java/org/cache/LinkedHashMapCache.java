package org.cache;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Queue;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;

class LinkedHashMapLastAddedCache<K, V> {
    public static final int DEFAULT_CAPACITY = 10;

    private final LinkedHashMap<K, V> store = new LinkedHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();

    private int capacity = DEFAULT_CAPACITY;

    public V get(K key) {
        return store.get(key);
    }

    public void put(K key, V value) {
        store.put(key, value);
        if (store.size() > capacity) {
            lock.lock();
            try {
                if (store.size() <= capacity) {
                    return;
                }
                removeEldest();
            } finally {
                lock.unlock();
            }
        }
    }

    private void removeEldest() {
        var iter = store.entrySet().iterator();
        if (iter.hasNext()) {
            iter.next();
            iter.remove();
        }
    }
}

class LinkedHashMapLRUCache<K, V> {
    public static final int DEFAULT_CAPACITY = 10;

    private final LinkedHashMap<K, V> store = new LinkedHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();

    private int capacity = DEFAULT_CAPACITY;

    public V get(K key) {
        var res = store.get(key);
        if (res == null) {
            return res;
        }
        lock.lock();
        try {
            if (store.get(key).equals(res)) {
                promoteToTail(key, res);
            }
            return res;
        } finally {
            lock.unlock();
        }
    }

    private void promoteToTail(K key, V val) {
        store.remove(key);
        store.put(key, val);
    }

    public V put(K key, V val) {
        lock.lock();
        try {
            var res = store.put(key, val);
            if (store.size() > capacity) {
                removeEldest();
            }
            return res;
        } finally {
            lock.unlock();
        }
    }

    private void removeEldest() {
        var iter = store.entrySet().iterator();
        if (iter.hasNext()) {
            iter.next();
            iter.remove();
        }
    }
}

class LinkedHashMapLRUTTlCache<K, V> {
    private static class TimedValue<V> {
        V value;
        Long expirationTime;

        public TimedValue(V value, Long expirationTime) {
            this.value = value;
            this.expirationTime = expirationTime;
        }
    }

    public static final int DEFAULT_CAPACITY = 10;
    public static final long DEFAULT_TTL_MINUTES = 10;

    private final LinkedHashMap<K, TimedValue<V>> store = new LinkedHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();

    private int capacity = DEFAULT_CAPACITY;
    private long ttl = Duration.ofMinutes(DEFAULT_TTL_MINUTES).getNano();

    public V get(K key) {
        var timedRes = store.get(key);
        if (timedRes.value == null) {
            return null;
        }
        lock.lock();
        try {
            if (store.get(key).equals(timedRes)) {
                if (System.nanoTime() < timedRes.expirationTime) {
                    promoteToTail(key, timedRes);
                } else {
                    store.remove(key);
                    return null;
                }
            }
            return timedRes.value;
        } finally {
            lock.unlock();
        }
    }

    private void promoteToTail(K key, TimedValue<V> tVal) {
        store.remove(key);
        tVal.expirationTime = System.nanoTime() + ttl;
        store.put(key, tVal);
    }

    public V put(K key, V val) {
        lock.lock();
        try {
            var res = store.put(
                    key,
                    new TimedValue<>(val, System.nanoTime() + ttl)
            );
            if (store.size() > capacity) {
                removeEldest();
            }
            return res != null ? res.value : null;
        } finally {
            lock.unlock();
        }
    }

    private void removeEldest() {
        var iter = store.entrySet().iterator();
        if (iter.hasNext()) {
            iter.next();
            iter.remove();
        }
    }
}

class LinkedHashMapLRUTTlCacheWithReaper<K, V> {
    private static class TimedValue<V> {
        V value;
        Long expirationTime;

        public TimedValue(V value, Long expirationTime) {
            this.value = value;
            this.expirationTime = expirationTime;
        }
    }

    private static class ExpiryToken<K> {
        K key;
        Long expTime;

        public ExpiryToken(K key, Long expTime) {
            this.key = key;
            this.expTime = expTime;
        }
    }

    public static final int DEFAULT_CAPACITY = 10;
    public static final long DEFAULT_TTL_MINUTES = 10;

    private final LinkedHashMap<K, TimedValue<V>> store = new LinkedHashMap<>();
    //private final ConcurrentLinkedQueue<ExpiryToken<K>> expiryTokens = new ConcurrentLinkedQueue<>(); // actually can use simple linked list, cause we modify queue only within lock
    private final Queue<ExpiryToken<K>> expiryTokens = new LinkedList<>();
    private final ReentrantLock lock = new ReentrantLock();

    private int capacity = DEFAULT_CAPACITY;
    private long ttl = Duration.ofMinutes(DEFAULT_TTL_MINUTES).getNano();

    public LinkedHashMapLRUTTlCacheWithReaper(int capacity) {
        this.capacity = capacity;
    }

    // reaper process
    {
        var executor = Executors.newSingleThreadExecutor();
        executor.submit(
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            reap();
                        } catch (InterruptedException e) {
                            throw new RuntimeException(e);
                        }
                    }
                }
        );
    }

    private void reap() throws InterruptedException {
        while (true) {
            var token = expiryTokens.peek();
            if (token != null && token.expTime < System.nanoTime()) {
                lock.lock();
                try {
                    expiryTokens.poll();
                    var retrievedVal = store.get(token.key);
                    if (retrievedVal != null && retrievedVal.expirationTime.equals(token.expTime)) {
                        store.remove(token.key);
                    }
                } finally {
                    lock.unlock();
                }
            } else {
                Thread.sleep(1000L);
            }
        }
    }

    public V get(K key) {
        var timedRes = store.get(key);
        if (timedRes.value == null) {
            return null;
        }
        lock.lock();
        try {
            if (store.get(key).equals(timedRes)) {
                if (System.nanoTime() < timedRes.expirationTime) {
                    promoteToTail(key, timedRes);
                } else {
                    store.remove(key);
                    return null;
                }
            }
            return timedRes.value;
        } finally {
            lock.unlock();
        }
    }

    private void promoteToTail(K key, TimedValue<V> tVal) {
        store.remove(key);
        tVal.expirationTime = System.nanoTime() + ttl;
        store.put(key, tVal);
    }

    public V put(K key, V val) {
        lock.lock();
        try {
            var res = store.put(
                    key,
                    new TimedValue<>(val, System.nanoTime() + ttl)
            );
            if (store.size() > capacity) {
                removeEldest();
            }
            return res != null ? res.value : null;
        } finally {
            lock.unlock();
        }
    }

    private void removeEldest() {
        var iter = store.entrySet().iterator();
        if (iter.hasNext()) {
            iter.next();
            iter.remove();
        }
    }
}

class LinkedHashMapSegmentedCache<K, V> {
    private final int DEFAULT_SEGMENT_SIZE = 1000;
    private int segmentSize = DEFAULT_SEGMENT_SIZE;
    private int capacity;
    private final LinkedHashMapLRUTTlCacheWithReaper<K, V>[] segments;

    public LinkedHashMapSegmentedCache(int capacity) {
        this.capacity = capacity;
        int segmentsCount = (int) Math.ceil((double) capacity / segmentSize);
        int perSeg = Math.max(1, capacity / segmentsCount);
        segments = new LinkedHashMapLRUTTlCacheWithReaper[segmentsCount];
        for (int i = 0; i < segmentsCount; i++) {
            segments[i] = new LinkedHashMapLRUTTlCacheWithReaper<K, V>(perSeg);
        }
    }

    public V put(K key, V val) {
        return segments[getSegment(key)].put(key, val);
    }

    public V get(K key) {
        return segments[getSegment(key)].get(key);
    }

    private int getSegment(K key) {
        int hash = key.hashCode();
        int ind = hash % segmentSize;
        return ind;
    }
}