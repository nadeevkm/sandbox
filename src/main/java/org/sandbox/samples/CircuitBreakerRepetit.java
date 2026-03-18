package org.sandbox.samples;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public final class CircuitBreakerRepetit<R> {
    private final int failuresThreshold = 10; // conseq failures to switch CLOSED/HALF_OPEN -> OPEN
    private final int successThreshold = 10; // conseq success to switch HALF_OPEN -> CLOSED
    private final int openDuration = 60_000;

    private final AtomicReference<StateInfo> stateRef = new AtomicReference<StateInfo>(
            new StateInfo(State.CLOSED, 0, 0, System.currentTimeMillis())
    );

    public R execute(Supplier<R> supplier){
        for (;;){
            var currState = stateRef.get();
            switch (currState.state){
                case CLOSED -> {
                    return wrappedClosedCall(supplier);
                }
                case OPEN -> {
                    if (System.currentTimeMillis() > currState.expiration){
                        stateRef.compareAndSet(currState, new StateInfo(State.HALF_OPEN, 0, 0, Long.MAX_VALUE));
                        continue;
                    }
                    throw new RuntimeException("CircuitBreaker is in open state");
                }
                case HALF_OPEN -> {
                    if (ThreadLocalRandom.current().nextBoolean()){
                        throw new RuntimeException("CircuitBreaker is in half-open state");
                    }
                    return wrappedHalfOpenCall(supplier);
                }
            }
        }
    }

    public R wrappedClosedCall(Supplier<R> supplier){
        try {
            var res = supplier.get();
            for (;;){
                var state = stateRef.get();
                if (state.state == State.CLOSED && state.failures != 0){
                    StateInfo newState = new StateInfo(State.CLOSED, 0, 0, Long.MAX_VALUE);
                    if (stateRef.compareAndSet(state, newState)){
                        break;
                    }
                } else {
                    break;
                }
            }
            return res;
        } catch (Exception ex){
            for (;;) {
                var state = stateRef.get();
                if (state.state == State.CLOSED) {
                    StateInfo newState;
                    if (state.failures + 1 >= failuresThreshold){
                        newState = new StateInfo(State.OPEN, 0, 0, System.currentTimeMillis() + openDuration);
                    } else {
                        newState = new StateInfo(State.CLOSED, 0, state.failures + 1, Long.MAX_VALUE);
                    }
                    if (stateRef.compareAndSet(state, newState)){
                        break;
                    }
                } else {
                    break;
                }
            }
            throw ex;
        }
    }

    public R wrappedHalfOpenCall(Supplier<R> supplier){
        try {
            var res = supplier.get();
            for (;;){
                var state = stateRef.get();
                if (state.state == State.HALF_OPEN){
                    StateInfo newState;
                    if (state.successes + 1 >= successThreshold){
                        newState = new StateInfo(State.CLOSED, 0, 0, Long.MAX_VALUE);
                    } else {
                        newState = new StateInfo(State.HALF_OPEN, state.successes + 1, 0, Long.MAX_VALUE);
                    }
                    if (stateRef.compareAndSet(state, newState)){
                        break;
                    }
                } else {
                    break;
                }
            }
            return res;
        } catch (Exception ex){
            for (;;) {
                var state = stateRef.get();
                if (state.state == State.HALF_OPEN) {
                    StateInfo newState;
                    if (state.failures + 1 >= failuresThreshold){
                        newState = new StateInfo(State.OPEN, 0, 0, System.currentTimeMillis() + openDuration);
                    } else {
                        newState = new StateInfo(State.HALF_OPEN, 0, state.failures + 1, Long.MAX_VALUE);
                    }
                    if (stateRef.compareAndSet(state, newState)){
                        break;
                    }
                } else {
                    break;
                }
            }
            throw ex;
        }
    }

    enum State {
        CLOSED, OPEN, HALF_OPEN
    }

    record StateInfo(
            State state,
            int successes,
            int failures,
            long expiration
    ){ }
}


class CircuitBreakerRepetitWithSeparateCounters<R> {
    private final int failuresThreshold = 10;
    private final int successThreshold  = 10;
    private final int openDurationMs    = 60_000;

    // State now only needs state + expiration
    private final AtomicReference<StateInfo> stateRef =
            new AtomicReference<>(new StateInfo(State.CLOSED, 0L));

    // Counters are separate; only meaningful in certain states
    private final AtomicInteger closedFailures = new AtomicInteger(0);
    private final AtomicInteger halfOpenSuccesses = new AtomicInteger(0);
    private final AtomicInteger halfOpenFailures  = new AtomicInteger(0);

    public R execute(Supplier<R> supplier) {
        for (;;) {
            var s = stateRef.get();
            switch (s.state) {
                case CLOSED -> { return callClosed(supplier); }
                case OPEN -> {
                    long now = System.currentTimeMillis();
                    if (s.expirationMs <= now &&
                            stateRef.compareAndSet(s, new StateInfo(State.HALF_OPEN, 0L))) {
                        // reset HALF_OPEN counters when we enter HALF_OPEN
                        halfOpenSuccesses.set(0);
                        halfOpenFailures.set(0);
                        continue;
                    }
                    throw new CircuitOpenException("OPEN");
                }
                case HALF_OPEN -> { return callHalfOpen(supplier); }
            }
        }
    }

    private R callClosed(Supplier<R> supplier) {
        try {
            R res = supplier.get();
            // only write when needed (common fast path: already 0)
            if (closedFailures.get() != 0) {
                closedFailures.set(0); // or lazySet(0)
            }
            return res;
        } catch (Exception ex) {
            int fails = closedFailures.incrementAndGet();
            if (fails >= failuresThreshold) {
                // transition to OPEN and reset counter
                closedFailures.set(0);
                toOpen();
            }
            throw ex;
        }
    }

    private R callHalfOpen(Supplier<R> supplier) {
        try {
            R res = supplier.get();
            if (halfOpenSuccesses.incrementAndGet() >= successThreshold) {
                // close circuit; reset counters
                halfOpenSuccesses.set(0);
                halfOpenFailures.set(0);
                stateRef.set(new StateInfo(State.CLOSED, 0L));
            }
            return res;
        } catch (Exception ex) {
            if (halfOpenFailures.incrementAndGet() >= failuresThreshold) {
                halfOpenSuccesses.set(0);
                halfOpenFailures.set(0);
                toOpen();
            }
            throw ex;
        }
    }

    private void toOpen() {
        for (;;) {
            var s = stateRef.get();
            if (s.state == State.OPEN) {
                return;
            }
            if (stateRef.compareAndSet(s, new StateInfo(State.OPEN, System.currentTimeMillis() + openDurationMs))) {
                return;
            }
        }
    }

    enum State { CLOSED, OPEN, HALF_OPEN }

    record StateInfo(State state, long expirationMs) {}

    static final class CircuitOpenException extends RuntimeException {
        CircuitOpenException(String msg) { super(msg); }
    }
}