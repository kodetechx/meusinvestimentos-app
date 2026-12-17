package com.kodetech.investimentos.domain.valuation

import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.money.BigMath
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

private val B252 = BigDecimal(252)

/** How an amount applied on `from` grows until `to`. Returns null when no indicator data exists at all. */
fun interface Curve {
    fun factor(from: LocalDate, to: LocalDate): Factor?
}

/**
 * INV-BR-25. [dailyRatePct]: SGS 12 (CDI) or 11 (Selic) as published, in % a.d.
 * [percentual]: 1.10 for 110%. [spreadAa]: Selic titles' spread, fraction a.a.
 */
class PosFixadoCurve(
    private val cal: BusinessCalendar,
    private val dailyRatePct: DatedSeries,
    private val percentual: BigDecimal = BigDecimal.ONE,
    spreadAa: BigDecimal = BigDecimal.ZERO,
) : Curve {
    private val spreadDaily = if (spreadAa.signum() == 0) BigDecimal.ONE
    else BigMath.pow(BigDecimal.ONE + spreadAa, BigDecimal.ONE.divide(B252, MC))

    // Accrual days (INV-BR-25) are the business days d with from ≤ d < to.
    // Running totals over the accrual days from [origin]: a lot's growth is product(to) ÷ product(from), instead of
    // multiplying every daily rate again for each lot and each date (charts value every lot at up to 60 dates).
    private var origin: LocalDate? = null
    private var next: LocalDate? = null
    private val days = ArrayList<LocalDate>()
    private val product = arrayListOf(BigDecimal.ONE)
    private val estimated = arrayListOf(0)
    private val missing = arrayListOf(0)

    @Synchronized
    override fun factor(from: LocalDate, to: LocalDate): Factor? {
        if (origin.let { it == null || from.isBefore(it) }) {
            origin = from; next = from
            days.clear(); product.subList(1, product.size).clear(); estimated.subList(1, estimated.size).clear(); missing.subList(1, missing.size).clear()
        }
        while (next!!.isBefore(to)) {
            val d = next!!
            next = d.plusDays(1)
            if (!cal.isBusinessDay(d)) continue
            val r = dailyRatePct.at(d)
            val daily = r?.let { (BigDecimal.ONE + it.value.divide(HUNDRED, MC).multiply(percentual, MC)).multiply(spreadDaily, MC) } ?: BigDecimal.ONE
            days += d
            product += product.last().multiply(daily, MC)
            estimated += estimated.last() + if (r?.estimado == true) 1 else 0
            missing += missing.last() + if (r == null) 1 else 0
        }
        val i = index(from)
        val j = index(to)
        if (j <= i) return Factor(BigDecimal.ONE, false)
        if (missing[j] - missing[i] > 0) return null
        return Factor(product[j].divide(product[i], MC), estimated[j] - estimated[i] > 0)
    }

    /** Position of the first accrual day on or after [d]. */
    private fun index(d: LocalDate): Int = days.binarySearch(d).let { if (it >= 0) it else -it - 1 }
}

/** INV-BR-26. [taxaAa] as a fraction (0.125 for 12,5% a.a.). */
class PrefixadoCurve(private val cal: BusinessCalendar, private val taxaAa: BigDecimal) : Curve {
    override fun factor(from: LocalDate, to: LocalDate): Factor {
        val du = cal.businessDaysBetween(from, to)
        return Factor(BigMath.pow(BigDecimal.ONE + taxaAa, BigDecimal(du).divide(B252, MC)), false)
    }
}

/**
 * INV-BR-27. [ipcaMonthlyPct]: SGS 433 keyed by the first day of each month, in % a.m.
 * [taxaAa] as a fraction.
 */
class IpcaMaisCurve(
    private val cal: BusinessCalendar,
    private val ipcaMonthlyPct: DatedSeries,
    private val taxaAa: BigDecimal,
) : Curve {
    override fun factor(from: LocalDate, to: LocalDate): Factor? {
        if (!to.isAfter(from)) return Factor.ONE
        var f = BigDecimal.ONE
        var est = false
        var m = YearMonth.from(from.plusDays(1))
        val last = YearMonth.from(to)
        while (m <= last) {
            val monthStart = m.atDay(1).minusDays(1)
            val monthEnd = m.atEndOfMonth()
            val duMonth = cal.businessDaysBetween(monthStart, monthEnd)
            val duIn = cal.businessDaysBetween(maxOf(from, monthStart), minOf(to, monthEnd))
            if (duIn > 0) {
                val ipca = ipcaMonthlyPct.at(m.atDay(1)) ?: return null
                est = est || ipca.estimado
                val base = BigDecimal.ONE + ipca.value.divide(HUNDRED, MC)
                f = f.multiply(BigMath.pow(base, BigDecimal(duIn).divide(BigDecimal(duMonth), MC)), MC)
            }
            m = m.plusMonths(1)
        }
        val du = cal.businessDaysBetween(from, to)
        f = f.multiply(BigMath.pow(BigDecimal.ONE + taxaAa, BigDecimal(du).divide(B252, MC)), MC)
        return Factor(f, est)
    }
}

/**
 * INV-BR-31. [ratePct]: SGS 195, % for each anniversary date. Deposits on days 29–31 have their
 * anniversary on day 1 of the following month; the balance changes only on anniversaries.
 */
class PoupancaCurve(private val ratePct: DatedSeries) : Curve {
    override fun factor(from: LocalDate, to: LocalDate): Factor? {
        val eff = if (from.dayOfMonth >= 29) from.withDayOfMonth(1).plusMonths(1) else from
        var f = BigDecimal.ONE
        var est = false
        var k = 1L
        while (true) {
            val a = eff.plusMonths(k)
            if (a.isAfter(to)) break
            val s = ratePct.at(a) ?: return null
            est = est || s.estimado
            f = f.multiply(BigDecimal.ONE + s.value.divide(HUNDRED, MC), MC)
            k++
        }
        return Factor(f, est)
    }
}

/** MANUAL (INV-BR-33): no growth between balance adjustments. */
val FLAT_CURVE = Curve { _, _ -> Factor.ONE }
