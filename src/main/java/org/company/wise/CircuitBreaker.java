package org.company.wise;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Function;

/*
    Provided by Irina Vasileva
 */
public class CircuitBreaker<T, R> {
    private enum State {
        CLOSED, OPENED, HALF_OPEN
    }
    private final int errThreshold;
    private final Duration timeout;
    private final Function<T, R> breakFun;
    // NOT THREAD SAFE ]:>
    private State state = State.CLOSED;
    private Instant stateTransitionAt = Instant.now();
    private int errCounter = 0;
    private Exception failFastWith;

    public CircuitBreaker(int errThreshold, Duration timeout, Function<T, R> function) {
        this.errThreshold = errThreshold;
        this.timeout = timeout;
        this.breakFun = function;
    }

    public R breakCircuit(T t) throws Exception {
        R result;
        switch (this.state) {
            case OPENED:
                if (Instant.now().isBefore(this.stateTransitionAt.plus(this.timeout))) {
                    throw this.failFastWith;
                } else {
                    this.state = State.HALF_OPEN;
                    this.stateTransitionAt = Instant.now();
                    this.errCounter = 0; // Proceed to 'HALF_OPEN'
                }
            case HALF_OPEN:
                if (Instant.now().isAfter(this.stateTransitionAt.plus(this.timeout))) {
                    this.state = State.CLOSED;
                    this.stateTransitionAt = Instant.now();
                    this.failFastWith = null;
                } // Continue execution at 'CLOSED'
            case CLOSED:
                try {
                    result = this.breakFun.apply(t);
                    break;
                } catch (Exception e) {
                    this.failFastWith = e;
                    this.errCounter++;
                    if (this.errCounter >= ((this.state == State.CLOSED) ? errThreshold : 1)) {
                        this.state = State.OPENED;
                        this.stateTransitionAt = Instant.now();
                    }
                    throw e;
                }
            default:
                throw new Exception("Java compiler can not detect exhaustive match");
        }
        return result;
    }
}
