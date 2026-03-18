package org.company.wise

import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Function

class FxCacheKt<KEY, VAL> (
    private val ttl: Int,
    private val dataProvider: Function<KEY, VAL>,
    private val clock: Clock = Clock.systemUTC()
) {
    private val objects: MutableMap<KEY, TimedValue<VAL>> = ConcurrentHashMap()

    fun get(key: KEY): VAL {
        return getOrLoad(key)!!.value
    }

    private fun getOrLoad(key: KEY): TimedValue<VAL>? {
        cleanUpCheck()

        val now = clock.millis()

        if (objects.containsKey(key)) return objects.computeIfAbsent(key) { ignore: KEY ->
            TimedValue(
                notNull(
                    dataProvider.apply(key)
                ), now
            )
        }
        else return objects.computeIfPresent(key) { k: KEY, v: TimedValue<VAL> ->
            if (v.loadedAt + ttl >= now) return@computeIfPresent v
            else return@computeIfPresent TimedValue<VAL>(notNull(dataProvider.apply(key)), now)
        }
    }

    private fun cleanUpCheck() {
        if (objects.size > 1000) {

        }
    }

    private fun notNull(value: VAL?): VAL {
        if (value == null) throw RuntimeException("Not null")
        return value
    }

    private class TimedValue<VAL>(val value: VAL, val loadedAt: Long)
}
