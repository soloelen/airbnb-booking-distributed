package ru.mai.booking.model

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document

@Document("rooms")
data class Room(
    @Id
    val id: String? = null,
    val address: String,
    val description: String,
    val attrs: Map<String, Any?> = emptyMap()
)
