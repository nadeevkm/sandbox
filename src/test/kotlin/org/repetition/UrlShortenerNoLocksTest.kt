package org.repetition

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class UrlShortenerNoLocksTest {

    val subj = UrlShortenerNoLocks()

    @Test
    fun `should create and resolve url`(){
        val long = "https://example.com/some/long/path"
        val short = subj.shortenUrl(long)
        assertEquals(long, subj.resolve(short))
    }

    @Test
    fun `shorten should be idempotent`(){
        val long = "https://example.com/some/long/path"

        val short1 = subj.shortenUrl(long)
        val short2 = subj.shortenUrl(long)

        assertEquals(short1, short2)
    }

    @Test
    fun `should delete mappings`(){
        val long = "https://example.com/some/long/path"
        val short = subj.shortenUrl(long)

        subj.deleteMapping(short)

        assertThrows<UrlShortenerException> {
            subj.resolve(short)
        }
    }

    @Test
    fun `should properly shorten url in concurrent env`(){
        val long = "https://example.com/some/long/path"
        val threads = 20
        val executor = Executors.newFixedThreadPool(threads)
        val startLatch = CountDownLatch(1)
        val endLatch = CountDownLatch(threads)
        val results = Collections.synchronizedList(mutableListOf<String?>())

        repeat(threads){
            executor.submit {
                try {
                    startLatch.await()
                    val short = subj.shortenUrl(long)
                    results.add(short)
                } finally {
                    endLatch.countDown()
                }
            }
        }

        startLatch.countDown()
        endLatch.await()
        executor.shutdown()

        assertTrue(results.isNotEmpty())
        val first = results.first()
        assertNotNull(first)
        for (r in results){
            assertEquals(first, r)
        }
        assertEquals(long, subj.resolve(first!!))
    }

    @Test
    fun `should throw exc on non available services - alternative`() { // via Callables
        val long = "https://example.com/some/long/path"
        val threads = 20

        val tPool = Executors.newFixedThreadPool(threads);
        val tasks = (1..20).map {
            Callable { subj.shortenUrl(long) }
        }
        val futures = tPool.invokeAll(tasks)

        val first = futures.first().get()
        assertNotNull(first)
        for (r in futures){
            assertEquals(first, r.get())
        }
        assertEquals(long, subj.resolve(first!!))
    }
}