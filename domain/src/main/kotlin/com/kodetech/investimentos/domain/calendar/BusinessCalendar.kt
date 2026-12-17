package com.kodetech.investimentos.domain.calendar

import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

val BRASILIA: ZoneId = ZoneId.of("America/Sao_Paulo")

/** INV-BR-02: "today" is always the Brasília calendar day of the injected clock. */
fun today(clock: Clock): LocalDate = LocalDate.now(clock.withZone(BRASILIA))

/**
 * INV-BR-07 / INV-BR-08. [overrides]: dates decreed later (true = holiday, false = not a holiday).
 */
class BusinessCalendar(private val overrides: Map<LocalDate, Boolean> = emptyMap()) {
    private val cache = ConcurrentHashMap<Int, Set<LocalDate>>()

    fun holidays(year: Int): Set<LocalDate> = cache.getOrPut(year) {
        val easter = easter(year)
        val fixed = listOf(
            LocalDate.of(year, 1, 1), LocalDate.of(year, 4, 21), LocalDate.of(year, 5, 1),
            LocalDate.of(year, 9, 7), LocalDate.of(year, 10, 12), LocalDate.of(year, 11, 2),
            LocalDate.of(year, 11, 15), LocalDate.of(year, 12, 25),
        )
        val consciencia = if (year >= 2024) listOf(LocalDate.of(year, 11, 20)) else emptyList()
        val moving = listOf(easter.minusDays(48), easter.minusDays(47), easter.minusDays(2), easter.plusDays(60))
        val base = (fixed + consciencia + moving).toMutableSet()
        overrides.filterKeys { it.year == year }.forEach { (d, h) -> if (h) base += d else base -= d }
        base
    }

    fun isHoliday(d: LocalDate) = d in holidays(d.year)

    fun isBusinessDay(d: LocalDate) =
        d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && !isHoliday(d)

    fun isB3Session(d: LocalDate) =
        isBusinessDay(d) && !(d.month == Month.DECEMBER && (d.dayOfMonth == 24 || d.dayOfMonth == 31))

    /** Business days after [start] up to and including [end] (0 if end ≤ start). */
    fun businessDaysBetween(start: LocalDate, end: LocalDate): Int {
        var n = 0
        var d = start.plusDays(1)
        while (!d.isAfter(end)) { if (isBusinessDay(d)) n++; d = d.plusDays(1) }
        return n
    }

    /** Business days d with from ≤ d < to, in order (accrual days of INV-BR-25). */
    fun accrualDays(from: LocalDate, to: LocalDate): Sequence<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { it.isBefore(to) }.filter(::isBusinessDay)

    /** Last B3 session on or before [d]. */
    fun lastSessionOnOrBefore(d: LocalDate): LocalDate {
        var x = d
        while (!isB3Session(x)) x = x.minusDays(1)
        return x
    }

    /** B3 sessions after [from] up to and including [to]. */
    fun sessionsBetween(from: LocalDate, to: LocalDate): Int {
        var n = 0
        var d = from.plusDays(1)
        while (!d.isAfter(to)) { if (isB3Session(d)) n++; d = d.plusDays(1) }
        return n
    }

    companion object {
        /** Anonymous Gregorian algorithm (Meeus/Jones/Butcher). */
        fun easter(y: Int): LocalDate {
            val a = y % 19; val b = y / 100; val c = y % 100
            val d = b / 4; val e = b % 4; val f = (b + 8) / 25; val g = (b - f + 1) / 3
            val h = (19 * a + b - d - g + 15) % 30
            val i = c / 4; val k = c % 4
            val l = (32 + 2 * e + 2 * i - h - k) % 7
            val m = (a + 11 * h + 22 * l) / 451
            val month = (h + l - 7 * m + 114) / 31
            val day = (h + l - 7 * m + 114) % 31 + 1
            return LocalDate.of(y, month, day)
        }
    }
}
