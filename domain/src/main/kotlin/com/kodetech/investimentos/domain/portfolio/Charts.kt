package com.kodetech.investimentos.domain.portfolio

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** §10.10 "Evolução do patrimônio" ranges. */
enum class EvolutionRange { M1, M6, A1, TUDO }

data class EvolutionPoint(val date: LocalDate, val patrimonio: BigDecimal, val investido: BigDecimal)

/** Sample dates from the range start to [today], at most [maxPoints] (always including both ends). */
fun sampleDates(start: LocalDate, today: LocalDate, maxPoints: Int = 60): List<LocalDate> {
    val days = ChronoUnit.DAYS.between(start, today)
    if (days <= 0) return listOf(today)
    val step = maxOf(1L, (days + maxPoints - 2) / (maxPoints - 1))
    return (generateSequence(start) { it.plusDays(step) }.takeWhile { it.isBefore(today) } + today).toList()
}

/** Patrimônio and Investido (cost of what is held) at the end of each sampled day. */
fun Valuator.evolution(
    assets: List<Asset>,
    entriesByAsset: Map<String, List<Entry>>,
    range: EvolutionRange,
    today: LocalDate,
): List<EvolutionPoint> {
    val first = entriesByAsset.values.flatten().minOfOrNull { it.data } ?: return emptyList()
    val start = when (range) {
        EvolutionRange.M1 -> today.minusMonths(1)
        EvolutionRange.M6 -> today.minusMonths(6)
        EvolutionRange.A1 -> today.minusYears(1)
        EvolutionRange.TUDO -> first
    }.let { maxOf(it, first) }
    return sampleDates(start, today).map { d ->
        var pat = BigDecimal.ZERO
        var inv = BigDecimal.ZERO
        for (a in assets) {
            val upTo = entriesByAsset[a.id].orEmpty().filter { !it.data.isAfter(d) }
            if (upTo.isEmpty()) continue
            val v = value(a, upTo, d)
            if (!v.open) continue
            pat += v.valor
            inv += v.custo
        }
        EvolutionPoint(d, pat, inv)
    }
}

/** One month of "Proventos por mês": amounts by asset (top [maxAssets] by 12-month total, the rest in [outros]). */
data class IncomeMonth(val month: YearMonth, val byAsset: List<Pair<Asset, BigDecimal>>, val outros: BigDecimal) {
    val total: BigDecimal get() = byAsset.fold(outros) { a, p -> a + p.second }
}

fun incomeByMonth(
    assets: List<Asset>,
    entriesByAsset: Map<String, List<Entry>>,
    months: List<YearMonth>,
    maxAssets: Int = 7,
): List<IncomeMonth> {
    val set = months.toSet()
    val inRange = assets.associateWith { a ->
        entriesByAsset[a.id].orEmpty().filter { it.tipo == EntryType.PROVENTO && YearMonth.from(it.data) in set }
    }.filterValues { it.isNotEmpty() }
    val top = inRange.entries.sortedByDescending { (_, es) -> es.fold(BigDecimal.ZERO) { s, e -> s + e.valor } }.take(maxAssets).map { it.key }
    return months.map { m ->
        fun sum(es: List<Entry>) = es.filter { YearMonth.from(it.data) == m }.fold(BigDecimal.ZERO) { s, e -> s + e.valor }
        IncomeMonth(
            m,
            top.map { it to sum(inRange.getValue(it)) },
            inRange.filterKeys { it !in top }.values.fold(BigDecimal.ZERO) { s, es -> s + sum(es) },
        )
    }
}

/** The last [n] months ending at [today]'s month, oldest first, not before [first]. */
fun lastMonths(today: LocalDate, n: Int, first: YearMonth? = null): List<YearMonth> {
    val cur = YearMonth.from(today)
    return (n - 1 downTo 0).map { cur.minusMonths(it.toLong()) }.filter { first == null || it >= first }
}
