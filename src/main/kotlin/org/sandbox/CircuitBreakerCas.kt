package org.sandbox

import java.time.Instant
import java.util.*
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicReference


class CircuitBreakerCas(
    private val service: Service,
    private val windowSizeMillis: Long,
    private val threshold: Int
) {
    private var state: AtomicReference<TimedState> = AtomicReference(TimedState(State.CLOSED, Instant.now()))
    private val errors: Deque<Instant> = ConcurrentLinkedDeque<Instant>()

    private val failFastException = RuntimeException("Failfast exception")
    private val random = Random()

    fun getState(): TimedState = state.get()

    fun call(): Boolean {
        return try {
            when (state.get().value) {
                State.OPEN -> throw failFastException
                State.HALF_OPEN -> {
                    if (random.nextBoolean()) {
                        wrappedCall()
                    } else {
                        throw failFastException
                    }
                }
                State.CLOSED -> wrappedCall()
            }
        } finally {
//            CompletableFuture.runAsync { checkState() }  -- dont really profitable compared to sync
            checkState()
        }
    }

    private fun wrappedCall(): Boolean {
        return try {
            service.call()
        } catch (ex: Exception) {
            errors.add(Instant.now())
            throw ex
        }
    }

    private fun checkState() {
        var stateSet: Boolean? = null
        while (stateSet == null || stateSet == false) {
            val savedState = state.get()

            if (errors.isNotEmpty()) {
                val windowStart = Instant.now().minusMillis(windowSizeMillis)
                while (errors.isNotEmpty() && errors.peekLast() < windowStart) {
                    errors.removeLast()
                }
            }

            // possible transitions
            // CLOSED -> OPEN -> HALF -> OPEN
            //                        -> CLOSED
            val errorCount = errors.size
            println("${Instant.now()}:   State: ${savedState.value}. Rejects: $errorCount")
            val newState = when {
                errorCount > threshold -> TimedState(State.OPEN, Instant.now())
                savedState.value == State.OPEN && timePassed() -> TimedState(State.HALF_OPEN, Instant.now())
                savedState.value == State.HALF_OPEN && timePassed() -> TimedState(State.CLOSED, Instant.now())
                else -> return // i.e. prev state remains, no state transition is needed
            }

            println("${Instant.now()}:   State: ${savedState.value}. Rejects: $errorCount. Next state --> ${newState.value}")
            stateSet = state.compareAndSet(savedState, newState)

            if (stateSet && newState.value != State.CLOSED) {
                errors.clear()
            }
        }
    }

    private fun timePassed(): Boolean {
        return state.get().timestamp.plusMillis(windowSizeMillis).isBefore(Instant.now())
    }

    data class TimedState(val value: State, val timestamp: Instant)

    enum class State { CLOSED, OPEN, HALF_OPEN }
}