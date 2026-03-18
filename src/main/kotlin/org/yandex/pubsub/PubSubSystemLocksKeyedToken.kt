package org.yandex.pubsub

import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock


/*

- subscribe(subscriberId, topic) : token

- publish(topic, message)

- unsubscribe(token)

datastore:
- topic1
    - subscriber1
    - subscriber2
- topic2
    - subscriber1

- token1 - topic2 - subscriber5


 */

interface Subscriber {
    fun consume(message: String)
    fun getId(): Long
}

class PubSubSystem(
    // stripes: Int = 64
) {
    val locks = ConcurrentHashMap<String, ReentrantLock>()
    // can use predefined number of locks - easier to have memory in control
    //     private val locks = Array(stripes) { ReentrantLock() }
    //    private fun lockFor(token: String) = locks[(token.hashCode() and Int.MAX_VALUE) % locks.size]
    //    => same as Math.floorMod(token.hashCode(), locks.length) but faster as hashCode() can be negative

    //val subscriptions = ConcurrentHashMap<String, MutableSet<Subscriber>>() // ConcurrentHashMap.newKeySet<Subscriber>() - can be used here
    val subscriptions =
        ConcurrentHashMap<String, ConcurrentHashMap<Long, Subscriber>>() // ConcurrentHashMap.newKeySet<Subscriber>() - can be used here
    val tokens = ConcurrentHashMap<String, Pair<String, Long>>()

    /*
        - add subscription and token population should be atomic
        options:
            - lock by topic-subscriberId key
              impr.: change tokens to set and jsut use this key
            - use one map for token storage as well
     */
    fun subscribe(topic: String, subscriber: Subscriber): String {
        val key = topic + subscriber.getId()
        val lock = locks.computeIfAbsent(key) { ReentrantLock() }
        lock.lock()
        try {
            val token = UUID.fromString(key).toString();
            if (!tokens.contains(token)) {
                val topicSubscr = subscriptions.computeIfAbsent(topic) { ConcurrentHashMap<Long, Subscriber>() }
                topicSubscr[subscriber.getId()] = subscriber
                tokens[token] = topic to subscriber.getId();
            }
            return token;
        } finally {
            lock.unlock()
        } // can be replaced with Kotlin lock.withLock {  }
    }

    fun publish(topic: String, message: String) {
        val topicSubscribers = subscriptions.get(topic)
            ?: throw RuntimeException("No such topic")
        val snapshot = topicSubscribers.values.toList() // create snapshot to avoid concurrent modifications interventions
        snapshot.forEach { subscriber ->
            CompletableFuture.runAsync { subscriber.consume(message) }
        }
    }

    fun unsubscribe(token: String) {
        val (topic, subscriberId) = tokens[token]
            ?: throw RuntimeException("Not found")
        val key = topic + subscriberId
        val lock = locks.computeIfAbsent(key) { ReentrantLock() }
        lock.lock()
        try {
            subscriptions.get(topic)!!.remove(subscriberId)
            tokens.remove(token)
        } finally {
            lock.unlock();
        }
    }
}