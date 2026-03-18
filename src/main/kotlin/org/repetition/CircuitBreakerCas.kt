package org.repetition

import java.time.Instant
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicReference


class CircuitBreakerCas(
    private val failuresThreshold: Int = 5, // consecutive failures to switch to OPEN
    private val successThreshold: Int = 5, // consecutive successes to switch to CLOSED (from HALF_OPEN)
    private val openDurationMillis: Long = 30_000
) {
    private val stateRef = AtomicReference<StateInfo>(StateInfo())

    tailrec fun <T> execute(call: () -> T): T {
        val currStateInfo = stateRef.get()
        return when (currStateInfo.state) {
            State.OPEN -> {
                if (Instant.now() < currStateInfo.timestamp.plusMillis(openDurationMillis)) {
                    throw CircuitBreakerFailFastException("Call was forbidden. ${currStateInfo.state}")
                } else {
                    checkOpenState()
                    execute(call)
                }
            }

            State.CLOSED -> {
                wrappedExecution(call)
            }

            State.HALF_OPEN -> {
                if (!ThreadLocalRandom.current().nextBoolean()) {
                    throw CircuitBreakerFailFastException("Call was forbidden. ${currStateInfo.state}")
                } else {
                    wrappedExecution(call)
                }
            }
        }
    }

    private fun checkOpenState() {
        while (true) {
            val oldStateInfo = stateRef.get()
            if (oldStateInfo.state != State.OPEN) {
                return
            }
            val newStateInfo = StateInfo(State.HALF_OPEN)
            if (stateRef.compareAndSet(oldStateInfo, newStateInfo)) {
                return
            }
        }
    }

    private fun <T> wrappedExecution(call: () -> T): T {
        try {
            val res = call()
            checkStateOnSuccess()
            return res
        } catch (e: Exception) {
            checkStateOnFailure()
            throw e
        }
    }

    fun checkStateOnSuccess() {
        while (true) {
            val oldStateInfo = stateRef.get()

            val newStateInfo = when (oldStateInfo.state) {
                State.OPEN -> return
                State.CLOSED -> if (oldStateInfo.failures == 0) {
                    return
                } else {
                    oldStateInfo.copy(failures = 0)
                }
                State.HALF_OPEN -> {
                    val successes = oldStateInfo.successes + 1
                    if (successes >= successThreshold) {
                        StateInfo() // -> CLOSED
                    } else {
                        oldStateInfo.copy(successes = successes, failures = 0)
                    }
                }
            }

            if (stateRef.compareAndSet(oldStateInfo, newStateInfo)) {
                return
            }
        }
    }

    fun checkStateOnFailure() {
        while (true) {
            val oldStateInfo = stateRef.get()
            if (oldStateInfo.state == State.OPEN) {
                return
            }
            val failures = oldStateInfo.failures + 1
            val newStateInfo = if (failures >= failuresThreshold) {
                StateInfo(State.OPEN)
            } else {
                oldStateInfo.copy(successes = 0, failures = failures)
            }
            if (stateRef.compareAndSet(oldStateInfo, newStateInfo)) {
                return
            }
        }
    }

    data class StateInfo(
        val state: State = State.CLOSED,
        val timestamp: Instant = Instant.now(),
        val successes: Int = 0,
        val failures: Int = 0,
    )

    enum class State { CLOSED, HALF_OPEN, OPEN }
}

class CircuitBreakerFailFastException(message: String = "Not provided") : RuntimeException(message)