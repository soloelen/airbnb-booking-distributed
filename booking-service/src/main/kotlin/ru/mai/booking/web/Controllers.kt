package ru.mai.booking.web

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import ru.mai.booking.model.Booking
import ru.mai.booking.model.Client
import ru.mai.booking.model.Room
import ru.mai.booking.search.OpenSearchGateway
import ru.mai.booking.search.RoomSearchResult
import ru.mai.booking.service.BookingService
import ru.mai.booking.service.CatalogService
import java.time.LocalDate

@RestController
@RequestMapping("/api/clients")
class ClientController(
    private val catalog: CatalogService
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody req: CreateClientRequest): Client =
        catalog.createClient(req.name)

    @GetMapping("/{id}")
    fun get(@PathVariable id: String): Client = catalog.getClient(id)
}

data class CreateClientRequest(
    @field:NotBlank @field:Size(max = 200)
    val name: String
)

@RestController
@RequestMapping("/api/rooms")
class RoomController(
    private val catalog: CatalogService,
    private val openSearch: OpenSearchGateway
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody req: CreateRoomRequest): Room =
        catalog.createRoom(req.address, req.description, req.attrs ?: emptyMap())

    @GetMapping("/{id}")
    fun get(@PathVariable id: String): Room = catalog.getRoom(id)

    @GetMapping("/search")
    fun search(
        @RequestParam(required = false) text: String?,
        @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) from: LocalDate,
        @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) to: LocalDate,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): RoomSearchResult = openSearch.searchRooms(text, from, to, page, size)
}

data class CreateRoomRequest(
    @field:NotBlank @field:Size(max = 500)
    val address: String,
    @field:NotBlank @field:Size(max = 10_000)
    val description: String,
    val attrs: Map<String, Any?>?
)

@RestController
@RequestMapping("/api/bookings")
class BookingController(
    private val bookingService: BookingService
) {
    @PostMapping("/prebook")
    @ResponseStatus(HttpStatus.CREATED)
    fun preBook(@Valid @RequestBody req: PreBookRequest): Booking =
        bookingService.preBook(req.roomId, req.clientId, req.dateFrom, req.dateTo)

    @PostMapping("/{id}/pay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun pay(@PathVariable id: String) {
        bookingService.pay(id)
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: String): Booking = bookingService.getBooking(id)
}

data class PreBookRequest(
    @field:NotBlank val roomId: String,
    @field:NotBlank val clientId: String,
    @field:NotNull val dateFrom: LocalDate,
    @field:NotNull val dateTo: LocalDate
)
