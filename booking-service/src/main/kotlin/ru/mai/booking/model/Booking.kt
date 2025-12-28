package ru.mai.booking.model

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.index.CompoundIndex
import org.springframework.data.mongodb.core.mapping.Document
import java.time.Instant
import java.time.LocalDate

@Document("bookings")
@CompoundIndex(name = "room_dates_status", def = "{'roomId': 1, 'dateFrom': 1, 'dateTo': 1, 'status': 1}")
data class Booking(
    @Id
    val id: String? = null,
    val roomId: String,
    val clientId: String,
    val dateFrom: LocalDate,
    val dateTo: LocalDate,
    val status: BookingStatus,
    val createdAt: Instant,
    val expiresAt: Instant? = null
)
