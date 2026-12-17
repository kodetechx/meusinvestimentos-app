package com.kodetech.investimentos.domain.yield

import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import java.time.LocalDate
import java.time.YearMonth

/** INV-BR-37: "Pagou em [monthsWithIncome] dos últimos 6 meses". [profile] is null when nothing was paid. */
data class IncomeObservation(val monthsWithIncome: Int, val profile: IncomeProfile?)

private fun completeMonths(today: LocalDate, n: Int): List<YearMonth> {
    val current = YearMonth.from(today)
    return (1..n).map { current.minusMonths(it.toLong()) }
}

private fun incomeMonths(entries: List<Entry>): Set<YearMonth> =
    entries.filter { it.tipo == EntryType.PROVENTO }.map { YearMonth.from(it.data) }.toSet()

fun observeIncome(entries: List<Entry>, today: LocalDate): IncomeObservation {
    val paid = incomeMonths(entries)
    // only months the asset was in the portfolio count; fewer than 3 is too little to observe anything
    val first = entries.minOfOrNull { YearMonth.from(it.data) } ?: return IncomeObservation(0, null)
    val window = completeMonths(today, 6).filter { it >= first }
    val n = window.count { it in paid }
    val profile = when {
        window.size < 3 -> null
        n >= window.size - 1 && n >= 3 -> IncomeProfile.PAGA_TODO_MES
        n >= 1 -> IncomeProfile.PAGA_AS_VEZES
        else -> null
    }
    return IncomeObservation(n, profile)
}

/**
 * INV-BR-37 notice for a FII held for 3+ complete months with no income in the last 3:
 * "Sem rendimentos registrados nos últimos 3 meses…".
 */
fun missingFiiIncome(entries: List<Entry>, today: LocalDate): Boolean {
    val firstBuy = entries.filter { it.tipo == EntryType.COMPRA }.minOfOrNull { it.data } ?: return false
    val last3 = completeMonths(today, 3)
    if (firstBuy.isAfter(last3.last().atDay(1).minusDays(1))) return false
    val paid = incomeMonths(entries)
    return last3.none { it in paid }
}
