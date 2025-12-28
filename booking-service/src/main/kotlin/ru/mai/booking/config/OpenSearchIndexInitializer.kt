package ru.mai.booking.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component
import ru.mai.booking.search.OpenSearchGateway

@Component
class OpenSearchIndexInitializer(
    private val openSearch: OpenSearchGateway,
    @Value("\${opensearch.index}") private val indexName: String
) {
    @EventListener(ApplicationReadyEvent::class)
    fun init() {
        val mappingJson = ClassPathResource("opensearch/rooms-index.json").inputStream.bufferedReader().readText()

        var last: Exception? = null
        repeat(30) { attempt ->
            try {
                openSearch.createIndexIfMissing(indexName, mappingJson)
                return
            } catch (e: Exception) {
                last = e
                Thread.sleep(2000)
            }
        }
        throw IllegalStateException("OpenSearch is not ready after retries", last)
    }
}
