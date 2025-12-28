package ru.mai.booking.model

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document

@Document("clients")
data class Client(
    @Id
    val id: String? = null,
    val name: String
)
