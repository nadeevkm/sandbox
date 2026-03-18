package org.sandbox

import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.kotlin.mockingDetails
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@Disabled
internal class RateLimiterTest {

    private val secondLimit = 500L
    private val subj = spy(RateLimiter(secondLimit))

    private val executor = Executors.newFixedThreadPool(6)

    @Test
    fun `should not allow more than limit requests in a second`() {
        val allows = AtomicInteger()
        val rejects = AtomicInteger()
//        val total = AtomicInteger()

        val tasks = (0..5).map { client ->
            Callable {
                val start = Instant.now()
                while (ChronoUnit.SECONDS.between(start, Instant.now()) <= 2) {
                    val allowed = subj.isAllowed(client % 3)
                    if (allowed) {
                        allows.incrementAndGet()
                    } else {
                        rejects.incrementAndGet()
                    }
//                    total.incrementAndGet()
                }
            }
        }
        executor.invokeAll(tasks).forEach { it.get() }

        val total = mockingDetails(subj).invocations.size
        Assertions.assertThat(allows.get()).isEqualTo(secondLimit * 3 * 2) // 3 clients, 2 seconds
        Assertions.assertThat(rejects.get()).isEqualTo(total - allows.get())
    }
}