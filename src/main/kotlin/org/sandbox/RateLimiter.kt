package org.sandbox

import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.temporal.ChronoUnit.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

open class RateLimiter(
//    private val hourLimit: Int
    private val secondLimit: Long
) {
    private val storage = ConcurrentHashMap<Int, BucketInfo>()
    private val locks = ConcurrentHashMap<Int, ReentrantLock>()

    open fun isAllowed(client: Int): Boolean {
        val lock = locks.computeIfAbsent(client) { ReentrantLock() }
        lock.lock()
        try {
            refill(client)
            return if (storage[client]!!.tokens > 0) {
                storage[client]!!.tokens -= 1
                true
            } else {
                false
            }
        } finally {
            lock.unlock()
        }
    }

    private fun refill(client: Int) {
        val bucketInfo = storage.computeIfAbsent(client) { BucketInfo(secondLimit, Instant.now()) }
        val (tokens, lastTimestamp) = bucketInfo
        val now = Instant.now()
        if (SECONDS.between(lastTimestamp, now) > 1){
            bucketInfo.tokens = secondLimit
            bucketInfo.updated = now
        } else {
//            val refill = updateTime.until(now, ChronoUnit.MILLIS) * secondLimit / 1000
//            bucketInfo.tokens = Math.min(secondLimit, tokens + refill)
//              bucketInfo.updated = now
        }
//        bucketInfo.updated = now
    }

    data class BucketInfo(var tokens: Long, var updated: Instant)
}