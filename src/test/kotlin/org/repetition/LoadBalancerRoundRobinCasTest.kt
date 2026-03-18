package org.repetition

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.RepeatedTest
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LoadBalancerRoundRobinCasTest {

    @Test
    fun `getNext throws when list is empty`() {
        val lb = LoadBalancerRoundRobinCas(emptyList())
        assertThrows<LoadBalancerRoundRobinException> {
            lb.getNext()
        }
    }

    @Test
    fun `round robin cycles through nodes in order`() {
        val a = Node("A")
        val b = Node("B")
        val c = Node("C")
        val lb = LoadBalancerRoundRobinCas(listOf(a, b, c))

        val base = listOf("A", "B", "C")
        val seq = (1..6).map { lb.getNext().address }

        // Определяем смещение старта и проверяем ротацию
        val startIdx = base.indexOf(seq.first())
        assertTrue(startIdx >= 0, "Unexpected first element: ${seq.first()}")

        for (i in seq.indices) {
            val expected = base[(startIdx + i) % base.size]
            assertEquals(expected, seq[i])
        }
    }

    @Test
    fun `register adds node to rotation`() {
        val a = Node("A")
        val b = Node("B")
        val lb = LoadBalancerRoundRobinCas(listOf(a))

        repeat(3) { assertEquals("A", lb.getNext().address) }

        lb.register(b)

        val seen = mutableSetOf<String>()
        repeat(10) { seen += lb.getNext().address }
        assertTrue(seen.containsAll(listOf("A", "B")))
    }

    @Test
    fun `unregister removes node from rotation`() {
        val a = Node("A")
        val b = Node("B")
        val lb = LoadBalancerRoundRobinCas(listOf(a, b))

        lb.unregister(b)

        repeat(5) {
            assertEquals("A", lb.getNext().address)
        }
    }

    @Test
    fun `checkHealth filters out unhealthy nodes`() {
        val a = Node("A", isHealthy = true)
        val b = Node("B", isHealthy = true)
        val c = Node("C", isHealthy = true)
        val lb = LoadBalancerRoundRobinCas(listOf(a, b, c))

        b.isHealthy = false
        c.isHealthy = false
        lb.checkHealth()

        repeat(5) { assertEquals("A", lb.getNext().address) }
    }

    @Test
    fun `concurrent getNext with register and unregister does not throw IndexOutOfBounds`() {
        val lb = LoadBalancerRoundRobinCas()

        val pool = Executors.newFixedThreadPool(3)
        val startLatch = CountDownLatch(1)

        val errors = Collections.synchronizedList(mutableListOf<Throwable>())
        val results = Collections.synchronizedList(mutableListOf<String>())

        pool.submit {
            try {
                startLatch.await()
                repeat(2000) {
                    try {
                        lb.register(Node("A"))
                    } catch (t: Throwable) {
                        errors += t
                    }
                }
            } catch (t: Throwable) {
                errors += t
            }
        }

        pool.submit {
            try {
                startLatch.await()
                repeat(2000) {
                    try {
                        lb.unregister(Node("A"))
                    } catch (t: Throwable) {
                        errors += t
                    }
                }
            } catch (t: Throwable) {
                errors += t
            }
        }

        pool.submit {
            try {
                startLatch.await()
                repeat(2000) {
                    try {
                        results.add(lb.getNext().address)
                    } catch (t: Throwable) {
                        errors += t
                    }
                }
            } catch (t: Throwable) {
                errors += t
            }
        }

        startLatch.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))

        assertTrue(results.isNotEmpty(), "Should have collected some results")
        //ssertTrue(errors.filter { it is IndexOutOfBoundsException }.isEmpty(), "Should not throw under concurrent access, but got: $errors")
        assertTrue(errors.none { it is IndexOutOfBoundsException }, "Should not throw under concurrent access, but got: $errors")
    }

    @RepeatedTest(3)
    fun `register and immediately getNext never throws`() {
        val lb = LoadBalancerRoundRobinCas()
        val newNode = Node("X")

        // Эмулируем частые конкурентные изменения состава
        repeat(1000) {
            lb.register(newNode)
            try {
                lb.getNext()
            } catch (t: Throwable) {
                fail("getNext should not throw after register: $t")
            }
            lb.unregister(newNode)
        }
    }
}