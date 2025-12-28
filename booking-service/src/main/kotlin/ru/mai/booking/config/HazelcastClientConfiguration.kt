package ru.mai.booking.config

import com.hazelcast.client.HazelcastClient
import com.hazelcast.client.config.ClientConfig
import com.hazelcast.core.HazelcastInstance
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class HazelcastClientConfiguration(
    @Value("\${hazelcast.clusterName}") private val clusterName: String,
    @Value("\${hazelcast.addresses}") private val addressesCsv: String
) {
    @Bean(destroyMethod = "shutdown")
    fun hazelcastInstance(): HazelcastInstance {
        val cfg = ClientConfig()
        cfg.clusterName = clusterName

        cfg.networkConfig.apply {
            addresses.addAll(
                addressesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            )
        }

        return HazelcastClient.newHazelcastClient(cfg)
    }
}
