package ru.mai.booking.config

import org.apache.http.HttpHost
import org.opensearch.client.RestClient
import org.opensearch.client.RestClientBuilder
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.net.URI

@Configuration
class OpenSearchConfiguration(
    @Value("\${opensearch.url}") private val url: String
) {
    @Bean(destroyMethod = "close")
    fun openSearchRestClient(): RestClient {
        val uri = URI.create(url)
        val host = HttpHost(uri.host, uri.port, uri.scheme)
        val builder: RestClientBuilder = RestClient.builder(host)
        return builder.build()
    }
}
