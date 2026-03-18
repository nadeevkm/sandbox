package org.sandbox

import org.assertj.core.api.Assertions.*
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.Test
import java.time.Duration


class LoadBalancerTest{
    val balancer = LoadBalancer()
    val monitoringService = MonitoringService(balancer)


    @Test
    fun `should throw exc on non available services`(){
        val exc = catchThrowable {
            balancer.nextService()
        }
        assertThat(exc).hasMessage("No available services!")
    }

    @Test
    fun `should correctly route`(){
        val service1 = ServiceInstance(monitoringService)
        val service2 = ServiceInstance(monitoringService)
        val service3 = ServiceInstance(monitoringService)

        val next1 = balancer.nextService()
        val next2 = balancer.nextService()
        val next3 = balancer.nextService()

        assertThat(next1.serviceId).isEqualTo(service1.serviceId)
        assertThat(next2.serviceId).isEqualTo(service2.serviceId)
        assertThat(next3.serviceId).isEqualTo(service3.serviceId)
    }

    @Test
    fun `should chose only health nodes`(){
        val service1 = ServiceInstance(monitoringService)
        val service2 = ServiceInstance(monitoringService)
        val service3 = ServiceInstance(monitoringService)

        service2.isHealthy = false
        service3.isHealthy = false

        await atMost Duration.ofSeconds(2) untilAsserted {
            val next1 = balancer.nextService()
            val next2 = balancer.nextService()
            val next3 = balancer.nextService()

            assertThat(next1.serviceId).isEqualTo(service1.serviceId)
            assertThat(next2.serviceId).isEqualTo(service1.serviceId)
            assertThat(next3.serviceId).isEqualTo(service1.serviceId)
        }

        service1.isHealthy = false

        await atMost Duration.ofSeconds(2) untilAsserted {
            val exc = catchThrowable {
                balancer.nextService()
            }
            assertThat(exc).hasMessage("No available services!")
        }
    }
}