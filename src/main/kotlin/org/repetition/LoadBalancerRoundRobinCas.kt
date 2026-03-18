package org.repetition

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class Node(
    val address: String = "some_address",
    var isHealthy: Boolean = true
)

class LoadBalancerRoundRobinCas(
    initialNodeList: List<Node> = emptyList<Node>()
) {
    private val nodesListRef = AtomicReference<List<Node>>(initialNodeList)
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val lastId = AtomicLong(0)

    init {
        scheduler.scheduleAtFixedRate(
            {
                try {
                    checkHealth()
                } catch (t: Throwable){
                    t.printStackTrace()
                }
            },
            0, 60_000, TimeUnit.MILLISECONDS
        )
    }

    fun getNext(): Node {
        //checkHealth()  // <-- emulation for tests, in reality-like concept it is run by scheduler / threadpoolexecutor
        val snapshot = nodesListRef.get()
        if (snapshot.isEmpty()) {
            throw LoadBalancerRoundRobinException()
        }
        val index = (lastId.incrementAndGet() % snapshot.size).toInt() // if lastId overflow is possible, then better use Math.floorMod(lastId.incrementAndGet(), snapshot.size)  - otherwise we can face negative values (-1 % 5) = -1
        return snapshot[index]
    }

    fun register(node: Node) {
        while (true) {
            val old = nodesListRef.get()
            val new = old + node
            if (nodesListRef.compareAndSet(old, new)) {
                return
            }
        }
    }

    fun checkHealth() {
        while (true) {
            val old = nodesListRef.get()
            val new = old.filter { it.isHealthy }
            if (nodesListRef.compareAndSet(old, new)) {
                return
            }
        }
    }

    fun unregister(node: Node) {
        while (true) {
            val old = nodesListRef.get()
            val new = old.filterNot { it == node }
            if (nodesListRef.compareAndSet(old, new)) {
                return
            }
        }
    }
}

class LoadBalancerRoundRobinException : RuntimeException()