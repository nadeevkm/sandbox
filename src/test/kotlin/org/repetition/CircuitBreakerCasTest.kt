package org.repetition

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertTrue

class CircuitBreakerCasTest {

    @Test
    fun `should switch to OPEN and throw circuit breaker exception after threshold`() {
        val cb = CircuitBreakerCas(2, 2)
        runCatching {
            cb.execute { throw IllegalArgumentException() }
        }
        assertThrows<IllegalArgumentException> {
            cb.execute { throw IllegalArgumentException() }
        }
        assertThrows<CircuitBreakerFailFastException> {
            cb.execute { throw IllegalArgumentException() }
        }
    }

    @Test
    fun `should switch to HALFOPEN after timeout and throw circuit breaker exception in half of the attempts`() {
        val cb = CircuitBreakerCas(2, 10, 1_000)
        // move to OPEN
        repeat(2) {
            runCatching {
                cb.execute { throw IllegalArgumentException() }
            }
        }
        // check OPEN
        assertThrows<CircuitBreakerFailFastException> {
            cb.execute { throw IllegalArgumentException() }
        }
        // wait for HALF_OPEN
        Thread.sleep(1_000)
        val exList = mutableListOf<Exception>()
        repeat(10) {
            try {
                cb.execute { throw IllegalArgumentException() }
            } catch (ex: Exception) {
                exList.add(ex)
            }
        }
        assertTrue { exList.any { it is IllegalArgumentException } }
        assertTrue { exList.any { it is CircuitBreakerFailFastException } }
    }

    @Test
    fun `should heal after successful attempts in HALFOPEN state`() {
        val cb = CircuitBreakerCas(10, 5, 1_000)
        // move to OPEN
        repeat(10) {
            runCatching {
                cb.execute { throw IllegalArgumentException() }
            }
        }
        // check OPEN
        assertThrows<CircuitBreakerFailFastException> {
            cb.execute { throw IllegalArgumentException() }
        }
        // wait for HALF_OPEN
        Thread.sleep(1_000)
        // heal to CLOSED
        repeat(15) {
            runCatching {
                cb.execute { Unit }
            }
        }

        val exList = mutableListOf<Exception>()
        repeat(10) {
            try {
                cb.execute { throw IllegalArgumentException() }
            } catch (ex: Exception) {
                exList.add(ex)
            }
        }
        assertTrue { exList.none { it is CircuitBreakerFailFastException } }
    }

    private fun <T> runConcurrently(
        threads: Int,
        action: () -> T
    ): List<Result<T>> {
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val start = CountDownLatch(1)
            val tasks = (0 until threads).map {
                Callable {
                    start.await()
                    runCatching { action() }
                }
            }
            val futures = tasks.map { pool.submit(it) }
            start.countDown()
            return futures.map { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `many concurrent failures trip breaker and subsequent calls fail-fast within open window`() {
        val failuresThreshold = 3
        val cb = CircuitBreakerCas(
            failuresThreshold = failuresThreshold,
            successThreshold = 2,
            openDurationMillis = 200
        )

        val results = runConcurrently(threads = 32) {
            cb.execute { throw IllegalStateException() }
        }

        val userErrors = results.count { it.isFailure && it.exceptionOrNull() is IllegalStateException }
        val failFasts = results.count { it.isFailure && it.exceptionOrNull() is CircuitBreakerFailFastException }

        assertTrue(userErrors >= failuresThreshold)
        assertTrue(failFasts >= 1)

        assertThrows<CircuitBreakerFailFastException> {
            cb.execute { 1 }
        }
    }

    @Test
    fun `all concurrent calls are rejected during OPEN window`() {
        val cb = CircuitBreakerCas(
            failuresThreshold = 1,
            successThreshold = 2,
            openDurationMillis = 200
        )

        assertThrows<RuntimeException> { cb.execute { throw IllegalStateException() } }

        val results = runConcurrently(threads = 16) { cb.execute { 42 } }
        assertTrue(results.all { it.isFailure && it.exceptionOrNull() is CircuitBreakerFailFastException })
    }

    @Test
    fun `after OPEN window concurrent calls let at least one probe through and breaker closes on first success`() {
        val cb = CircuitBreakerCas(
            failuresThreshold = 1,
            successThreshold = 1,
            openDurationMillis = 50
        )

        assertThrows<RuntimeException> { cb.execute { throw IllegalStateException() } }

        Thread.sleep(60)

        val results = runConcurrently(threads = 24) {
            cb.execute { 100 }
        }

        val successes = results.count { it.isSuccess && it.getOrNull() == 100 }
        assertTrue(successes >= 1)

        // -> CLOSED
        assertDoesNotThrow { cb.execute { 100 } }
    }


    @Test
    fun `mixed concurrent traffic below threshold does not necessarily open breaker (stability property)`() {
        val cb = CircuitBreakerCas(
            failuresThreshold = 5,
            successThreshold = 2,
            openDurationMillis = 100
        )

        val pool = Executors.newFixedThreadPool(32)
        val start = CountDownLatch(1)
        val done = CountDownLatch(1)
        val stop = arrayOf(false)

        val successes = AtomicInteger(0)
        val userErrors = AtomicInteger(0)
        val fastFails = AtomicInteger(0)

        try {
            // 16 потоков делают успешные вызовы
            repeat(16) {
                pool.submit {
                    start.await()
                    while (!stop[0]) {
                        try {
                            cb.execute { 1 }
                            successes.incrementAndGet()
                        } catch (e: CircuitBreakerFailFastException) {
                            fastFails.incrementAndGet()
                        }
                    }
                }
            }
            // 16 потоков иногда бросают ошибку (но в среднем чаще успех), чтобы не накапливать подряд 5 провалов
            repeat(16) {
                pool.submit {
                    start.await()
                    var i = 0
                    while (!stop[0]) {
                        try {
                            cb.execute {
                                i++
                                if (i % 7 == 0) throw RuntimeException("sporadic") else 2
                            }
                            successes.incrementAndGet()
                        } catch (e: CircuitBreakerFailFastException) {
                            fastFails.incrementAndGet()
                        } catch (_: RuntimeException) {
                            userErrors.incrementAndGet()
                        }
                    }
                }
            }

            start.countDown()
            // Погоняем трафик немного
            assertTrue(done.await(150, TimeUnit.MILLISECONDS).not())
        } finally {
            stop[0] = true
            pool.shutdown()
            pool.awaitTermination(1, TimeUnit.SECONDS)
        }

        // Свойство: при «разбавленных» ошибках (не подряд) брейкер большую часть времени остаётся CLOSED,
        // т.е. быстрых отказов должно быть немного или ноль.
        assertTrue(fastFails.get() == 0 || fastFails.get() < userErrors.get(),
            "При перемежающихся ошибках быстрых отказов должно быть заметно меньше, чем пользовательских исключений"
        )

        // И мы всё ещё должны уметь выполнять обычный вызов
        assertDoesNotThrow { cb.execute { 123 } }
    }

    /** Повторяет действие, пока оно не выполнится без CircuitBreakerFailFastException. */
    private fun <T> eventually(
        attempts: Int = 200,
        pauseMillis: Long = 2,
        action: () -> T
    ): T {
        var last: Throwable? = null
        repeat(attempts) {
            try {
                return action()
            } catch (e: CircuitBreakerFailFastException) {
                last = e
                Thread.sleep(pauseMillis)
            }
        }
        throw AssertionError("Action never succeeded within $attempts attempts. Last=$last")
    }
}