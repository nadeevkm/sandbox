package org

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MultiThreadedTest {

    @Test
    fun `concurrent test`(){
        val results = runConcurrently<String>(10){
            "aaa" + "bbb"
        }
        assertTrue { results.all {it == "aaabbbb"} }
    }

    fun <T> runConcurrently(threads: Int, task: () -> T) : List<T> {
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)

        try {
            val futures = List(threads) { task ->
                pool.submit<T> {
                    start.await()
                    task()
                }
            }
            start.countDown()
            return futures.map { it.get() }
        } finally {
            pool.shutdown();
        }
    }
}