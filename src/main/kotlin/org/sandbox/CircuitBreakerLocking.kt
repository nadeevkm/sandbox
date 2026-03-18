package org.sandbox

import java.time.Instant
import java.util.*
import java.util.concurrent.locks.ReentrantLock


open class Service {
    open fun call(): Boolean {
        return true
    }
}

class CircuitBreakerLocking(
    private val service: Service,
    private val secondsThreshold: Long
) {
    private var state: State = State.CLOSED
    private val successes: Deque<Instant> = LinkedList<Instant>()
    private val rejects: Deque<Instant> = LinkedList<Instant>()
    private val lock = ReentrantLock()
    private var lastBlocked = false

    fun call(): Boolean {
        lock.lock()
        try {
            checkState()
            return when (state) {
                State.OPEN -> false
                State.HALF_OPEN -> {
                    var res = false
                    if (lastBlocked) {
                        res = service.call()
                        recordRes(res)
                    }
                    lastBlocked = !lastBlocked
                    res
                }
                State.CLOSED -> {
                    val res = service.call()
                    recordRes(res)
                    res
                }
            }
        } finally {
            lock.unlock()
        }
    }

    private fun recordRes(res: Boolean) {
        if (res) {
            if (rejects.size > 0) {
                successes.add(Instant.now())
            }
        } else {
            rejects.add(Instant.now())
        }
    }

    private fun checkState() {
        val startedFrom = Instant.now().minusSeconds(secondsThreshold)
        while (successes.isNotEmpty() && successes.peekLast() < startedFrom) {
            successes.removeLast()
        }
        while (rejects.isNotEmpty() && rejects.peekLast() < startedFrom) {
            rejects.removeLast()
        }
        state = when {
            (successes.size + rejects.size == 0) -> State.CLOSED
            (successes.size / (successes.size + rejects.size)) == 1 -> State.CLOSED // or merge this string and previous to rejects.size == 0
            (successes.size / (successes.size + rejects.size)) >= 0.5 -> State.HALF_OPEN
            else -> State.OPEN
        }
    }

    enum class State { CLOSED, OPEN, HALF_OPEN }
}

// how to call it
// time window
//  >50% failed -> closed
//