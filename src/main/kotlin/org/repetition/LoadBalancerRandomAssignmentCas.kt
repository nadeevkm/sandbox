package org.repetition

import java.util.Collections.emptyList
import java.util.concurrent.Executors
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

//class Node(
//    val address: String = "some_address",
//    var isHealthy: Boolean = true
//)

class LoadBalancerRandomAssignmentCas(
    initialNodeList: List<Node> = emptyList<Node>()
) {
    private val nodesListRef = AtomicReference<List<Node>>(initialNodeList)
    private val scheduler = Executors.newSingleThreadScheduledExecutor()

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
            throw LoadBalancerRandomAssignmentException()
        }
        val index = ThreadLocalRandom.current().nextInt(snapshot.size) // ThreadLocalRandom is more performant than simple Random in multithreaded env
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

class LoadBalancerRandomAssignmentException : RuntimeException()