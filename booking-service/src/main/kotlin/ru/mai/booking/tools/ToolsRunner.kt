package ru.mai.booking.tools

import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVRecord
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.CommandLineRunner
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.stereotype.Component
import ru.mai.booking.model.Booking
import ru.mai.booking.model.BookingStatus
import ru.mai.booking.model.Client
import ru.mai.booking.model.Room
import ru.mai.booking.repo.BookingRepository
import ru.mai.booking.repo.ClientRepository
import ru.mai.booking.repo.RoomRepository
import ru.mai.booking.search.OpenSearchGateway
import ru.mai.booking.util.DateRange
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import java.util.zip.GZIPInputStream
import kotlin.system.exitProcess

@Component
class ToolsRunner(
    @Value("\${app.mode:}") private val mode: String,
    @Value("\${app.roomsCsv:}") private val roomsCsv: String,
    @Value("\${app.roomsLimit:20000}") private val roomsLimit: Int,
    @Value("\${app.clientsCount:20000}") private val clientsCount: Int,
    @Value("\${app.bookingsCount:200000}") private val bookingsCount: Int,
    @Value("\${app.freeDatesHorizonDays:180}") private val horizonDays: Long,
    private val ctx: ConfigurableApplicationContext,
    private val roomRepo: RoomRepository,
    private val clientRepo: ClientRepository,
    private val bookingRepo: BookingRepository,
    private val openSearch: OpenSearchGateway
) : CommandLineRunner {

    override fun run(vararg args: String?) {
        if (mode.isBlank()) return

        try {
            when (mode) {
                "loadRooms" -> loadRooms()
                "loadClients" -> loadClients()
                "generateBookings" -> generateBookings()
                "reindexRooms" -> reindexRooms()
                else -> {
                    println("Unknown app.mode=$mode")
                    println("Supported: loadRooms | loadClients | generateBookings | reindexRooms")
                }
            }
        } finally {
            ctx.close()
            exitProcess(0)
        }
    }

    private fun get(rec: CSVRecord, key: String): String? =
        if (rec.isMapped(key)) rec.get(key) else null

    private fun loadRooms() {
        require(roomsCsv.isNotBlank()) { "Provide --app.roomsCsv=/path/to/listings.csv.gz" }

        val path = Path.of(roomsCsv)
        require(Files.exists(path)) { "File does not exist: $roomsCsv" }

        val input = Files.newInputStream(path).let { ins ->
            if (roomsCsv.endsWith(".gz")) GZIPInputStream(ins) else ins
        }
        val reader: BufferedReader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))

        val csv = CSVFormat.DEFAULT
            .builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .build()

        val parser = csv.parse(reader)
        var count = 0

        val today = LocalDate.now()
        val freeDates = DateRange.horizon(today, horizonDays)

        parser.use { p ->
            for (rec in p) {
                if (count >= roomsLimit) break

                val id = get(rec, "id")?.trim()?.ifBlank { null } ?: continue

                val name = get(rec, "name")?.trim()?.takeIf { it.isNotBlank() } ?: "Room $id"
                val description = (
                    get(rec, "description")
                        ?: get(rec, "summary")
                        ?: get(rec, "space")
                        ?: name
                ).take(10000)

                val city = (get(rec, "city") ?: get(rec, "market") ?: "").trim()
                val neighbourhood = (get(rec, "neighbourhood") ?: get(rec, "neighbourhood_cleansed") ?: "").trim()
                val street = (get(rec, "street") ?: get(rec, "smart_location") ?: "").trim()
                val address = listOf(street, neighbourhood, city).filter { it.isNotBlank() }.joinToString(", ")
                    .ifBlank { "Unknown address" }

                val attrs = mutableMapOf<String, Any?>()
                attrs["host_id"] = get(rec, "host_id")?.trim()?.toLongOrNull()
                attrs["room_type"] = get(rec, "room_type")
                attrs["property_type"] = get(rec, "property_type")
                attrs["accommodates"] = get(rec, "accommodates")?.trim()?.toIntOrNull()
                attrs["bedrooms"] = get(rec, "bedrooms")?.trim()?.toIntOrNull()
                attrs["beds"] = get(rec, "beds")?.trim()?.toIntOrNull()
                attrs["bathrooms"] = get(rec, "bathrooms")?.trim()?.toDoubleOrNull()

                val priceRaw = get(rec, "price")?.trim()
                attrs["price"] = priceRaw
                    ?.replace("$", "")
                    ?.replace("€", "")
                    ?.replace(",", "")
                    ?.toDoubleOrNull()

                attrs["minimum_nights"] = get(rec, "minimum_nights")?.trim()?.toIntOrNull()
                attrs["maximum_nights"] = get(rec, "maximum_nights")?.trim()?.toIntOrNull()

                val room = Room(id = id, address = address, description = description, attrs = attrs)
                roomRepo.save(room)
                openSearch.indexRoom(room, freeDates)

                count++
                if (count % 1000 == 0) println("Loaded rooms: $count")
            }
        }

        println("Loaded rooms: $count")
    }

    private fun loadClients() {
        var count = 0
        while (count < clientsCount) {
            val id = "c_${count + 1}"
            val client = Client(id = id, name = "Client ${count + 1}")
            clientRepo.save(client)
            count++
            if (count % 5000 == 0) println("Loaded clients: $count")
        }
        println("Loaded clients: $count")
    }

    private fun generateBookings() {
        val roomIds = roomRepo.findAll().mapNotNull { it.id }
        val clientIds = clientRepo.findAll().mapNotNull { it.id }
        require(roomIds.isNotEmpty()) { "No rooms in DB. Run loadRooms first." }
        require(clientIds.isNotEmpty()) { "No clients in DB. Run loadClients first." }

        val rnd = ThreadLocalRandom.current()
        val base = LocalDate.now()
        var created = 0
        var attempts = 0L

        while (created < bookingsCount && attempts < bookingsCount.toLong() * 25L) {
            attempts++

            val roomId = roomIds[rnd.nextInt(roomIds.size)]
            val clientId = clientIds[rnd.nextInt(clientIds.size)]

            val start = base.plusDays(rnd.nextLong(horizonDays.coerceAtLeast(30)))
            val len = rnd.nextInt(1, 8) // 1..7 nights
            val end = start.plusDays(len.toLong())

            if (bookingRepo.existsPaidOverlap(roomId, start, end)) continue

            val now = Instant.now()
            val booking = Booking(
                id = UUID.randomUUID().toString(),
                roomId = roomId,
                clientId = clientId,
                dateFrom = start,
                dateTo = end,
                status = BookingStatus.PAID,
                createdAt = now,
                expiresAt = null
            )
            bookingRepo.save(booking)
            openSearch.removeFreeDates(roomId, start, end)

            created++
            if (created % 10000 == 0) println("Generated bookings (PAID): $created, attempts=$attempts")
        }

        println("Generated bookings (PAID): $created (attempts=$attempts)")
    }

    private fun reindexRooms() {
        val today = LocalDate.now()
        val freeDates = DateRange.horizon(today, horizonDays)
        var count = 0
        roomRepo.findAll().forEach { room ->
            openSearch.indexRoom(room, freeDates)
            count++
            if (count % 5000 == 0) println("Reindexed rooms: $count")
        }
        println("Reindexed rooms: $count")
    }
}
