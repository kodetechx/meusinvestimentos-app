package com.kodetech.investimentos.domain.portfolio

import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.money.BigMath
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** INV-BR-08: time of the daily update (Brasília), configuration rather than logic. Retries per INV-BR-40. */
object MarketSchedule {
    val DAILY_RUN: LocalTime = LocalTime.of(21, 30)
    val RETRY_EVENING: LocalTime = LocalTime.of(23, 30)
    val RETRY_MORNING: LocalTime = LocalTime.of(7, 0)
    const val MAX_ATTEMPTS = 3

    /**
     * The day whose closing data the update is about: today once the daily run time has passed,
     * else yesterday (so the 07:00 retry still works for the previous evening's file).
     */
    fun referenceDate(nowBrasilia: ZonedDateTime): LocalDate =
        if (nowBrasilia.toLocalTime() >= DAILY_RUN) nowBrasilia.toLocalDate() else nowBrasilia.toLocalDate().minusDays(1)

    /** Next of the three daily slots (07:00 retry, 21:30 run, 23:30 retry) strictly after [nowBrasilia]. */
    fun nextRun(nowBrasilia: ZonedDateTime): ZonedDateTime {
        val today = nowBrasilia.toLocalDate()
        return (0L..1L).flatMap { d -> listOf(RETRY_MORNING, DAILY_RUN, RETRY_EVENING).map { today.plusDays(d).atTime(it).atZone(nowBrasilia.zone) } }
            .first { it.isAfter(nowBrasilia) }
    }
}

private val FRACTIONAL = Regex("^[A-Z]{4}\\d{1,2}F$")

/** §10.7: fractional-market tickers ("PETR4F") are quoted by their base ticker in the regular lot market. */
fun b3QuoteTicker(ticker: String): String = if (FRACTIONAL.matches(ticker)) ticker.dropLast(1) else ticker

/** INV-BR-43: a price older than 3 B3 sessions is "cotação desatualizada". */
fun isStale(priceDate: LocalDate, today: LocalDate, cal: BusinessCalendar): Boolean =
    cal.sessionsBetween(priceDate, cal.lastSessionOnOrBefore(today)) > 3

/** CDI or Selic in % a.a. from the published daily rate in % a.d.: (1 + d)^252 − 1. */
fun annualFromDaily(dailyPct: BigDecimal): BigDecimal =
    (BigMath.pow(BigDecimal.ONE + dailyPct.divide(HUNDRED, MC), BigDecimal(252)) - BigDecimal.ONE).multiply(HUNDRED)

/** IPCA 12 months, computed from SGS 433 (product of the 12 latest monthly factors), in %. Null with fewer than 12. */
fun ipca12m(monthlyPct: List<BigDecimal>): BigDecimal? {
    if (monthlyPct.size < 12) return null
    val f = monthlyPct.takeLast(12).fold(BigDecimal.ONE) { a, m -> a.multiply(BigDecimal.ONE + m.divide(HUNDRED, MC), MC) }
    return (f - BigDecimal.ONE).multiply(HUNDRED)
}
