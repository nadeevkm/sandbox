package org.sandbox.samples;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.LinkedList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;


class MultithreadTest {

    @Test
    void shouldCheckSmth() throws ExecutionException, InterruptedException {

        var pool = Executors.newFixedThreadPool(10);
        var start = new CountDownLatch(1);

        var futures = new LinkedList<Future<Integer>>();
        for (int i = 0; i < 10; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return 10;
            }));
        }

        start.countDown();

        futures.stream()
                .map(it -> {
                    try {
                        return it.get();
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    } catch (ExecutionException e) {
                        throw new RuntimeException(e);
                    }
                })
                .forEach( it -> Assertions.assertEquals(10, it));

        var results = new LinkedList<Integer>();
        for (var fut : futures) {
            results.add(fut.get());
        }
        pool.shutdown();

        for (var res : results) {
            Assertions.assertEquals(10, res);
        }

        Assertions.assertThrows(IllegalStateException.class, () -> {
            throw new IllegalStateException("");
        });
    }
}
