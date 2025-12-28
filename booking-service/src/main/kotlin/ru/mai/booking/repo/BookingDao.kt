package ru.mai.booking.repo

import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.stereotype.Repository
import ru.mai.booking.model.BookingStatus
import java.time.Instant

@Repository
class BookingDao(
    private val template: MongoTemplate
) {
    fun markPaidIfPending(bookingId: String): Boolean {
        val q = Query(
            Criteria.where("_id").`is`(bookingId)
                .and("status").`is`(BookingStatus.PENDING_PAYMENT.name)
        )
        val u = Update().set("status", BookingStatus.PAID.name)
        val res = template.updateFirst(q, u, "bookings")
        return res.modifiedCount == 1L
    }

    fun markExpiredIfPending(bookingId: String, now: Instant): Boolean {
        val q = Query(
            Criteria.where("_id").`is`(bookingId)
                .and("status").`is`(BookingStatus.PENDING_PAYMENT.name)
                .and("expiresAt").lt(now)
        )
        val u = Update().set("status", BookingStatus.EXPIRED.name)
        val res = template.updateFirst(q, u, "bookings")
        return res.modifiedCount == 1L
    }
}
