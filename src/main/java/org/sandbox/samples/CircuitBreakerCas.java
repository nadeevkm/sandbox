package org.sandbox.samples;

import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicReference;

public final class CircuitBreakerCas {

    private final int failuresThreshold;   // consecutive failures to switch to OPEN
    private final int successThreshold;    // consecutive successes to switch to CLOSED (from HALF_OPEN)
    private final long openDurationMillis;

    private final AtomicReference<StateInfo> stateRef = new AtomicReference<>(new StateInfo());

    // Constructors (since Java has no default args)
    public CircuitBreakerCas() {
        this(5, 5, 30_000L);
    }

    public CircuitBreakerCas(int failuresThreshold, int successThreshold, long openDurationMillis) {
        if (failuresThreshold <= 0 || successThreshold <= 0 || openDurationMillis <= 0) {
            throw new IllegalArgumentException("All thresholds and durations must be positive.");
        }
        this.failuresThreshold = failuresThreshold;
        this.successThreshold = successThreshold;
        this.openDurationMillis = openDurationMillis;
    }

    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    public <T> T execute(ThrowingSupplier<T> call) throws Exception {
        Objects.requireNonNull(call, "call");
        for (;;) {
            StateInfo curr = stateRef.get();
            switch (curr.state) {
                case OPEN -> {
                    if (Instant.now().isBefore(curr.timestamp.plusMillis(openDurationMillis))) {
                        throw new CircuitBreakerFailFastException("Call was forbidden. " + curr.state);
                    } else {
                        checkOpenState();
                        // re-check loop
                        continue;
                    }
                }
                case CLOSED -> {
                    return wrappedExecution(call);
                }
                case HALF_OPEN -> {
                    if (!ThreadLocalRandom.current().nextBoolean()) {
                        throw new CircuitBreakerFailFastException("Call was forbidden. " + curr.state);
                    } else {
                        return wrappedExecution(call);
                    }
                }
            }
        }
    }

    private void checkOpenState() {
        for (;;) {
            StateInfo oldState = stateRef.get();
            if (oldState.state != State.OPEN) {
                return;
            }
            StateInfo newState = new StateInfo(State.HALF_OPEN); // timestamp = now
            if (stateRef.compareAndSet(oldState, newState)) {
                return;
            }
        }
    }

    private <T> T wrappedExecution(ThrowingSupplier<T> call) throws Exception {
        try {
            T res = call.get();
            checkStateOnSuccess();
            return res;
        } catch (Exception e) {
            // match Kotlin behavior: any Exception triggers failure accounting, then rethrow
            checkStateOnFailure();
            throw e;
        }
    }

    public void checkStateOnSuccess() {
        for (;;) {
            StateInfo old = stateRef.get();
            StateInfo updated;

            switch (old.state) {
                case OPEN -> {
                    return; // ignore successes while OPEN
                }
                case CLOSED -> {
                    if (old.failures == 0) {
                        return;
                    } else {
                        // reset failures; keep timestamp
                        updated = old.copy(old.state, old.timestamp, 0, 0);
                    }
                }
                case HALF_OPEN -> {
                    int successes = old.successes + 1;
                    if (successes >= successThreshold) {
                        // transition to CLOSED, fresh timestamp
                        updated = new StateInfo(State.CLOSED);
                    } else {
                        // increment successes, reset failures; keep timestamp
                        updated = old.copy(State.HALF_OPEN, old.timestamp, successes, 0);
                    }
                }
                //break;
                default -> throw new IllegalStateException("Unexpected state: " + old.state);
            }

            if (stateRef.compareAndSet(old, updated)) {
                return;
            }
        }
    }

    public void checkStateOnFailure() {
        for (;;) {
            StateInfo old = stateRef.get();
            if (old.state == State.OPEN) {
                return; // already open
            }
            int failures = old.failures + 1;
            StateInfo updated = (failures >= failuresThreshold)
                    ? new StateInfo(State.OPEN) // fresh timestamp
                    : old.copy(old.state, old.timestamp, 0, failures); // reset successes, keep timestamp

            if (stateRef.compareAndSet(old, updated)) {
                return;
            }
        }
    }

    public enum State { CLOSED, HALF_OPEN, OPEN }

    private static final class StateInfo {
        final State state;
        final Instant timestamp;
        final int successes;
        final int failures;

        StateInfo() {
            this(State.CLOSED);
        }

        StateInfo(State state) {
            this(state, Instant.now(), 0, 0);
        }

        StateInfo(State state, Instant timestamp, int successes, int failures) {
            this.state = state;
            this.timestamp = timestamp;
            this.successes = successes;
            this.failures = failures;
        }

        StateInfo copy(State state, Instant timestamp, int successes, int failures) {
            return new StateInfo(state, timestamp, successes, failures);
        }
    }

    public static class CircuitBreakerFailFastException extends RuntimeException {
        public CircuitBreakerFailFastException() {
            super("Not provided");
        }
        public CircuitBreakerFailFastException(String message) {
            super(message);
        }
    }
}


class CircuitBreakerCas11 {

    private final int failuresThreshold;   // consecutive failures to switch to OPEN
    private final int successThreshold;    // consecutive successes to switch to CLOSED (from HALF_OPEN)
    private final long openDurationMillis;

    public CircuitBreakerCas11() {
        this(10, 10, 10_000);
    }

    public CircuitBreakerCas11(int failuresThreshold, int successThreshold, long openDurationMillis) {
        this.failuresThreshold = failuresThreshold;
        this.successThreshold = successThreshold;
        this.openDurationMillis = openDurationMillis;
    }


    

}