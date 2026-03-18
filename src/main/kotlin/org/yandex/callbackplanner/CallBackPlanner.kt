package org.yandex.callbackplanner

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CallBackPlanner {

    fun plan(schedule: String, callback: () -> Unit){
        val scheduler = Executors.newScheduledThreadPool(
            Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        )

        scheduler.scheduleAtFixedRate(
            Runnable {
                callback()
            },
            1,
            2,
             TimeUnit.MILLISECONDS
        )
    }
}