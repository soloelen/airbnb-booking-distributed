package ru.mai.booking.service

import com.hazelcast.core.HazelcastInstance
import com.hazelcast.map.IMap
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import ru.mai.booking.model.*
import ru.mai.booking.repo.BookingDao
import ru.mai.booking.repo.BookingRepository
import ru.mai.booking.repo.ClientRepository
import ru.mai.booking.repo.RoomRepository
import ru.mai.booking.search.OpenSearchGateway
import ru.mai.booking.util.DateRange
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

@Service
class CatalogService(
    private val roomRepo: RoomRepository,
    private val clientRepo: ClientRepository,
    private val openSearch: OpenSearchGateway,
    @Value("\${app.freeDatesHorizonDays}") private val horizonDays: Long
) {
    fun createRoom(address: String, description: String, attrs: Map<String, Any?>): Room {
        val saved = roomRepo.save(Room(address = address, description = description, attrs = attrs))
        val freeDates = DateRange.horizon(LocalDate.now(), horizonDays)
        openSearch.indexRoom(saved, freeDates)
        return saved
    }

    fun createClient(name: String): Client = clientRepo.save(Client(name = name))

    fun getRoom(id: String): Room = roomRepo.findById(id).orElseThrow { IllegalArgumentException("Room not found") }
    fun getClient(id: String): Client = clientRepo.findById(id).orElseThrow { IllegalArgumentException("Client not found") }
}

@Service
class BookingService(
    private val bookingRepo: BookingRepository,
    private val bookingDao: BookingDao,
    private val catalog: CatalogService,
    private val hazelcast: HazelcastInstance,
    private val openSearch: OpenSearchGateway,
    @Value("\${hazelcast.mapName}") private val mapName: String,
    @Value("\${app.paymentWindowSeconds}") private val paymentWindowSeconds: Long
) {
    private val blocks: IMap<String, RoomBlock> by lazy { hazelcast.getMap(mapName) }

    fun preBook(roomId: String, clientId: String, from: LocalDate, to: LocalDate): Booking {
        require(from.isBefore(to)) { "dateFrom must be < dateTo" }

        catalog.getRoom(roomId)
        catalog.getClient(clientId)

        val bookingId = UUID.randomUUID().toString()
        val ttl = paymentWindowSeconds.coerceAtLeast(30)
        val blockKey = roomId
        val block = RoomBlock(bookingId = bookingId, expiresAtEpochMs = System.currentTimeMillis() + ttl * 1000)

        val prev = blocks.putIfAbsent(blockKey, block, ttl, TimeUnit.SECONDS)
        if (prev != null) throw IllegalStateException("Room is locked (another payment in progress)")

        try {
            val conflict = bookingRepo.existsPaidOverlap(roomId, from, to)
            if (conflict) throw IllegalStateException("Room is already booked for these dates")

            val now = Instant.now()
            val booking = Booking(
                id = bookingId,
                roomId = roomId,
                clientId = clientId,
                dateFrom = from,
                dateTo = to,
                status = BookingStatus.PENDING_PAYMENT,
                createdAt = now,
                expiresAt = now.plusSeconds(ttl)
            )
            return bookingRepo.save(booking)
        } catch (e: Exception) {
            blocks.remove(blockKey, block)
            throw e
        }
    }

    fun pay(bookingId: String) {
        val booking = bookingRepo.findById(bookingId).orElseThrow { IllegalArgumentException("Booking not found") }

        if (booking.status != BookingStatus.PENDING_PAYMENT) return

        val exp = booking.expiresAt
        if (exp != null && exp.isBefore(Instant.now())) {
            bookingDao.markExpiredIfPending(bookingId, Instant.now())
            releaseBlockIfOwned(booking.roomId, bookingId)
            return
        }

        val updated = bookingDao.markPaidIfPending(bookingId)
        if (!updated) return

        // remove now-booked days from freeDates
        openSearch.removeFreeDates(booking.roomId, booking.dateFrom, booking.dateTo)

        releaseBlockIfOwned(booking.roomId, bookingId)
    }

    fun getBooking(id: String): Booking =
        bookingRepo.findById(id).orElseThrow { IllegalArgumentException("Booking not found") }

    private fun releaseBlockIfOwned(roomId: String, bookingId: String) {
        val key = roomId
        val cur = blocks.get(key)
        if (cur?.bookingId == bookingId) {
            blocks.remove(key)
        }
    }
}
