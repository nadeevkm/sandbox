package org.sandbox

import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor

internal class UrlShortenerTest{
    val shortener = UrlShortener()
    val threads = 10;
    val threadPool = Executors.newFixedThreadPool(threads);

    init {

    }

    @Test
    fun `should throw exc on non available services`(){
        val tPool = Executors.newFixedThreadPool(threads);
        val tasks = (1..10).map {
            Callable { shortener.shortenUrl("http://check.com/very/long/urlllllllllllll") }
        }
        val futures = tPool.invokeAll(tasks)
        futures.forEach { it.get() }

        Assertions.assertThat(shortener.getCount()).isEqualTo(1)
    }

    @Test
    fun `should run in parallel`(){
        // 1) Callable
        val tasks = (1..threads).map {
            Callable {
                shortener.shortenUrl("url")
            }
        }
        val futures = threadPool.invokeAll(tasks)
        futures.forEach { it.get() }
    }
}