package ru.mai.booking.search

import com.fasterxml.jackson.databind.ObjectMapper
import org.opensearch.client.Request
import org.opensearch.client.ResponseException
import org.opensearch.client.RestClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import ru.mai.booking.model.Room
import ru.mai.booking.util.DateRange
import java.io.IOException
import java.time.LocalDate

@Component
class OpenSearchGateway(
    private val client: RestClient,
    private val mapper: ObjectMapper,
    @Value("\${opensearch.index}") private val indexName: String
) {

    fun createIndexIfMissing(index: String = indexName, mappingJson: String) {
        try {
            client.performRequest(Request("HEAD", "/$index"))
            return // exists
        } catch (_: Exception) {
            // ignore and try create
        }
        val req = Request("PUT", "/$index")
        req.setJsonEntity(mappingJson)
        client.performRequest(req)
    }

    fun indexRoom(room: Room, freeDates: List<String>) {
        val id = room.id ?: throw IllegalArgumentException("Room must have id")
        val doc = mapOf(
            "roomId" to id,
            "address" to room.address,
            "description" to room.description,
            "attrs" to room.attrs,
            "freeDates" to freeDates
        )
        val req = Request("PUT", "/$indexName/_doc/$id")
        req.setJsonEntity(mapper.writeValueAsString(doc))
        client.performRequest(req)
    }

    fun removeFreeDates(roomId: String, from: LocalDate, to: LocalDate) {
        val days = DateRange.days(from, to)
        val payload = mapOf(
            "script" to mapOf(
                "lang" to "painless",
                "source" to "if (ctx._source.freeDates != null) { ctx._source.freeDates.removeAll(params.days); }",
                "params" to mapOf("days" to days)
            )
        )
        val req = Request("POST", "/$indexName/_update/$roomId")
        req.setJsonEntity(mapper.writeValueAsString(payload))
        try {
            client.performRequest(req)
        } catch (e: ResponseException) {
            if (e.response.statusLine.statusCode != 404) throw e
        }
    }

    fun searchRooms(text: String?, from: LocalDate, to: LocalDate, page: Int, size: Int): RoomSearchResult {
        val days = DateRange.days(from, to)
        val fromOffset = (page.coerceAtLeast(0)) * size.coerceAtLeast(1)

        val must = mutableListOf<Any>()
        if (!text.isNullOrBlank()) {
            must.add(
                mapOf(
                    "multi_match" to mapOf(
                        "query" to text,
                        "fields" to listOf("address^2", "description", "attrs.*")
                    )
                )
            )
        }

        val filter = listOf(
            mapOf(
                "terms_set" to mapOf(
                    "freeDates" to mapOf(
                        "terms" to days,
                        "minimum_should_match_script" to mapOf(
                            "source" to "params.num_terms",
                            "params" to mapOf("num_terms" to days.size)
                        )
                    )
                )
            )
        )

        val query = mapOf(
            "from" to fromOffset,
            "size" to size,
            "_source" to listOf("roomId", "address", "description", "attrs"),
            "query" to mapOf(
                "bool" to mapOf(
                    "must" to must,
                    "filter" to filter
                )
            )
        )

        val req = Request("POST", "/$indexName/_search")
        req.setJsonEntity(mapper.writeValueAsString(query))
        val resp = client.performRequest(req)
        val body = resp.entity.content.bufferedReader().readText()
        val root = mapper.readTree(body)
        val total = root.path("hits").path("total").path("value").asLong(0)
        val hits = root.path("hits").path("hits")
        val items = hits.map { h ->
            val src = h.path("_source")
            RoomSearchItem(
                roomId = src.path("roomId").asText(),
                address = src.path("address").asText(),
                description = src.path("description").asText(),
                attrs = mapper.convertValue(src.path("attrs"), Map::class.java) as Map<String, Any?>
            )
        }
        return RoomSearchResult(total = total, page = page, size = size, items = items)
    }
}

data class RoomSearchItem(
    val roomId: String,
    val address: String,
    val description: String,
    val attrs: Map<String, Any?>
)

data class RoomSearchResult(
    val total: Long,
    val page: Int,
    val size: Int,
    val items: List<RoomSearchItem>
)
