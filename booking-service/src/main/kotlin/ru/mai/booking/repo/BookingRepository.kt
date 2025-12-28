package ru.mai.booking.repo

import org.springframework.data.mongodb.repository.MongoRepository
import org.springframework.data.mongodb.repository.Query
import ru.mai.booking.model.Booking
import ru.mai.booking.model.BookingStatus
import java.time.LocalDate

interface BookingRepository : MongoRepository<Booking, String> {

    @Query(
        value = """{ 'roomId': ?0, 'status': 'PAID', 'dateFrom': { ${'$'}lt: ?2 }, 'dateTo': { ${'$'}gt: ?1 } }""",
        exists = true
    )
    fun existsPaidOverlap(roomId: String, from: LocalDate, to: LocalDate): Boolean

    @Query(
        value = """{ 'roomId': ?0, 'status': { ${'$'}in: ['PAID','PENDING_PAYMENT'] }, 'dateFrom': { ${'$'}lt: ?2 }, 'dateTo': { ${'$'}gt: ?1 } }""",
        exists = true
    )
    fun existsActiveOverlap(roomId: String, from: LocalDate, to: LocalDate): Boolean

    @Query(value = "{ '_id': ?0, 'status': 'PENDING_PAYMENT' }", exists = true)
    fun isPending(bookingId: String): Boolean
}
