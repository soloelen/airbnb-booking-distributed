package ru.mai.booking.util

import java.time.LocalDate

object DateRange {
    fun days(from: LocalDate, to: LocalDate): List<String> {
        require(from.isBefore(to)) { "from must be < to" }
        val out = ArrayList<String>()
        var d = from
        while (d.isBefore(to)) {
            out.add(d.toString())
            d = d.plusDays(1)
        }
        return out
    }

    fun horizon(from: LocalDate, days: Long): List<String> {
        val to = from.plusDays(days)
        return this.days(from, to)
    }
}
