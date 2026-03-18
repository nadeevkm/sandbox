package org.sandbox.samples;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CircuitBreakerCasTest {

    @Test
    public void shouldCheck() throws Exception {
        CircuitBreakerCas cb = new CircuitBreakerCas();

        String body = cb.execute(() -> {
            // Any checked exception is fine to throw here
            if (Math.random() < 0.01) throw new java.io.IOException("Flaky IO");
            return "ok";
        });

        assertThrows(RuntimeException.class, () -> {
            cb.execute(() -> { throw new java.io.IOException("Flaky IO");});
        });
    }

    @Test
    @Timeout(10)
    void open_state_failfast_under_heavy_concurrency() throws Exception {
        // Trip to OPEN in 1 failure; keep the window long enough to run the burst safely.
        CircuitBreakerCas cb = new CircuitBreakerCas(/*failures*/1, /*successes*/3, /*openMillis*/1_000);

        AtomicInteger runCount = new AtomicInteger(0);
        // Trip OPEN with one failing call (callable is actually executed here).
        assertThrows(IOException.class, () -> cb.execute(() -> {
            runCount.incrementAndGet();
            throw new IOException("initial boom");
        }));

        // Now concurrently try to call during the OPEN window.
        int threads = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(threads);

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                awaitQuietly(start); //-->start.await();
                assertThrows(
                        CircuitBreakerCas.CircuitBreakerFailFastException.class,
                        () -> cb.execute(() -> {
                            // If this runs, the breaker wasn't OPEN when checked (bad!)
                            runCount.incrementAndGet();
                            return "should-not-run";
                        })
                );
            }));
        }

        // Fire the starting gun, all threads run inside the OPEN window.
        start.countDown();

        // All should complete quickly with fail-fast exceptions.
        for (Future<?> f : futures) {
            f.get(500, TimeUnit.MILLISECONDS);
        }
        pool.shutdownNow();

        // Only the initial failing call should have executed the callable.
        assertEquals(1, runCount.get(), "Callable must not run while OPEN");
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(ie);
        }
    }
}

