package org.sandbox

import java.util.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.locks.ReentrantLock


data class ServiceInstance(
    private val monitoringService: MonitoringService,
    val serviceId: String = UUID.randomUUID().toString(),
    var isHealthy: Boolean = true
) {
    init {
        monitoringService.addService(this)
    }
}

class MonitoringService(
    private val loadBalancer: LoadBalancer,
    private val services: HashMap<String, ServiceInstance> = HashMap<String, ServiceInstance>()
) {
    init {
        startHealthChecks()
    }

    fun addService(service: ServiceInstance) {
        services[service.serviceId] = service
        loadBalancer.addService(service)
    }

    private fun startHealthChecks() {
        val healthCheckProcess = Thread {
            while (true) {
                val iterator = services.entries.iterator()
                while (iterator.hasNext()) {
                    val service = iterator.next().value
                    if (service.isHealthy.not()) {
//                        loadBalancer.markUnhealthy(service.serviceId)
                        loadBalancer.removeService(service.serviceId)
                        iterator.remove()
                    }
                }
                Thread.sleep(1000)
            }
        }
        healthCheckProcess.start()
    }
}

// Round Robin using Deque - not good, cause when we poll and put service in the back of queue once again, we can lost that data if a crash happens between these two processes
class LoadBalancerDeque {
    private val services: Deque<ServiceInstance> = LinkedList<ServiceInstance>()
    private val unhealthy = HashSet<String>()
    private val lock = ReentrantLock()

    fun addService(service: ServiceInstance) {
        services.add(service)
    }

//    fun removeService(serviceId: String) {
//        lock.lock()
//        services.removeIf { it.serviceId == serviceId }
//        lock.unlock()
//    }

    fun markUnhealthy(serviceId: String) {
        unhealthy.add(serviceId)
    }

    fun nextService(): ServiceInstance {
        if (services.isEmpty()) {
            throw RuntimeException("No available services!")
        }
        lock.lock()
        var service = services.poll()
        if (service.serviceId in unhealthy) {
            unhealthy.remove(service.serviceId)
            var found = false
            while (services.isNotEmpty()) {
                service = services.poll()
                if (service.serviceId in unhealthy) {
                    unhealthy.remove(service.serviceId)
                } else {
                    found = true
                    break
                }
            }
            if (!found) {
                lock.unlock() // !!!! -- need to unlock locks in finally { } block
                throw RuntimeException("No available services!")
            }
        }
        services.add(service)
        lock.unlock()
        return service
    }
}


// nextService() will be called much more that add and remove, so we need to keep it O(n) (which reduce our options down to ArrayList and HashMap), while others can be O(n)
// since we need to do RoundRobin, hashMap won't do, so we'll use ArrayList
class LoadBalancer {
    private val services = CopyOnWriteArrayList<ServiceInstance>()
    private var lastOneInd = -1
    private val lock = ReentrantLock()

    fun addService(service: ServiceInstance) {
        services.add(service)
    }

    fun removeService(serviceId: String) {
        lock.lock()
        try {
            services.removeIf { it.serviceId == serviceId }
            if (lastOneInd >= services.size) {
                lastOneInd = 0
            }
        } finally {
            lock.unlock()
        }
    }

    fun nextService(): ServiceInstance {
        if (services.isEmpty()) {
            throw RuntimeException("No available services!")
        }
        lock.lock()
        try {
            lastOneInd = (lastOneInd + 1) % services.size
            return services[lastOneInd]
        } finally {
            lock.unlock()
        }
    }
}