package ru.mai.booking.util

import kotlin.test.Test
import kotlin.test.assertEquals
import java.time.LocalDate

class DateRangeTest {
    @Test
    fun `days uses from inclusive to exclusive`() {
        val out = DateRange.days(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-04"))
        assertEquals(listOf("2026-01-01", "2026-01-02", "2026-01-03"), out)
    }
}
