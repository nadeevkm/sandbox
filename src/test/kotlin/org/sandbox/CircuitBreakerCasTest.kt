package org.sandbox

import org.assertj.core.api.Assertions
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.Test
import org.mockito.kotlin.*
import java.lang.Thread.sleep
import java.time.Duration
import java.util.*
import java.util.concurrent.Executors

internal class CircuitBreakerCasTest {

    private val mockedService = mock<Service>()
    private val subj = CircuitBreakerCas(mockedService, 500, 300)
    private val executor = Executors.newFixedThreadPool(10)

    @Test
    fun `should change state upon errors CLOSE-OPEN-HALF-CLOSE`() {
        // given
        var stage1 = 1000
        val random = Random()
        whenever(mockedService.call()).thenAnswer {
            if (stage1 > 0) {
                stage1--
                if (1 + random.nextInt(100) >= 70) {
                    true
                } else {
                    throw RuntimeException("Error arose")
                }
            } else {
                //stage 2
                true
            }
        }

        // when
        val tasks = (1..5).map {
            Runnable {
                sleep(100)
                while (true) {
                    sleep(5)
                    kotlin.runCatching { subj.call() }
                }
            }
        }.forEach {
            executor.submit(it)   // or can do right through executor (1..3).map { executor.submit { sleep(1000) ...
        }
//        executor.invokeAll(tasks)  ---> !!! blocks thread till all futures are done

        // then
        await atMost Duration.ofSeconds(3) untilAsserted {
            Assertions.assertThat(subj.getState().value).isEqualTo(CircuitBreakerCas.State.CLOSED)
        }

        await atMost Duration.ofSeconds(3) untilAsserted {
            Assertions.assertThat(subj.getState().value).isEqualTo(CircuitBreakerCas.State.OPEN)
        }

        await atMost Duration.ofSeconds(3) untilAsserted {
            Assertions.assertThat(subj.getState().value).isEqualTo(CircuitBreakerCas.State.HALF_OPEN)
        }

        await atMost Duration.ofSeconds(3) untilAsserted {
            Assertions.assertThat(subj.getState().value).isEqualTo(CircuitBreakerCas.State.CLOSED)
        }

        await atMost Duration.ofSeconds(3) untilAsserted {
            Assertions.assertThat(subj.getState().value).isEqualTo(CircuitBreakerCas.State.CLOSED)
        }


        await atMost Duration.ofSeconds(5) untilAsserted {
            verify(mockedService, atLeast(3000)).call()

//            Assertions.assertThat(mockingDetails(mockedService).invocations.size)
//                .isGreaterThan(3000) // CAS works really fast
        }
    }

//    @Test
//    fun test2() {
//        val random = Random()
//        whenever(mockedService.call()).thenAnswer {
//            if (1 + random.nextInt(100) >= 60) {
//                true
//            } else {
//                throw RuntimeException("Error arose")
//            }
//        }
//
//        val tasks = (1..10).map {
//            Callable {
//                repeat(10000) {
//                    sleep(3)
//                    kotlin.runCatching { subj.call() }
//                }
//            }
//        }
//        executor.invokeAll(tasks)
//
//        await atMost Duration.ofSeconds(3) untilAsserted {
//            Assertions.assertThat(subj.getState()).isEqualTo(CircuitBreakerCas.State.CLOSED)
//        }
//
//        await atMost Duration.ofSeconds(3) untilAsserted {
//            Assertions.assertThat(mockingDetails(subj).invocations.size).isEqualTo(10000)
//        }
//    }
}