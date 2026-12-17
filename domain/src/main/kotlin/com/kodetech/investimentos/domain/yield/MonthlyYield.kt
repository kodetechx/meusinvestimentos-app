package com.kodetech.investimentos.domain.yield

import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

data class MonthlyYield(
    val vIni: BigDecimal,
    val vFim: BigDecimal,
    val aportes: BigDecimal,
    val retiradas: BigDecimal,
    val proventos: BigDecimal,
) {
    /** INV-BR-35: V_fim − V_ini − Aportes + Retiradas + Proventos. */
    val rendimento: BigDecimal get() = vFim - vIni - aportes + retiradas + proventos
    val base: BigDecimal get() = vIni + aportes
    /** Null when the base is zero (shown as "—"). */
    val pct: BigDecimal? get() = if (base.signum() == 0) null else rendimento.divide(base, MC).multiply(HUNDRED)
    val valorizacao: BigDecimal get() = rendimento - proventos

    operator fun plus(o: MonthlyYield) =
        MonthlyYield(vIni + o.vIni, vFim + o.vFim, aportes + o.aportes, retiradas + o.retiradas, proventos + o.proventos)

    companion object {
        val ZERO = MonthlyYield(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    }
}

/**
 * INV-BR-35 for one asset. [valueAt] is the asset's value at the end of a day (0 when it held nothing);
 * the current month ends at [today].
 */
fun monthlyYield(entries: List<Entry>, month: YearMonth, today: LocalDate, valueAt: (LocalDate) -> BigDecimal): MonthlyYield {
    val start = month.atDay(1)
    val end = minOf(month.atEndOfMonth(), today)
    val inMonth = entries.filter { !it.data.isBefore(start) && !it.data.isAfter(end) }
    fun sum(types: Set<EntryType>, f: (Entry) -> BigDecimal) =
        inMonth.filter { it.tipo in types }.fold(BigDecimal.ZERO) { a, e -> a + f(e) }
    val custos = { e: Entry -> e.custos ?: BigDecimal.ZERO }
    return MonthlyYield(
        vIni = valueAt(start.minusDays(1)),
        vFim = valueAt(end),
        aportes = sum(setOf(EntryType.COMPRA, EntryType.APLICACAO)) { it.valor + custos(it) },
        retiradas = sum(setOf(EntryType.VENDA, EntryType.RESGATE)) { it.valor - custos(it) },
        proventos = sum(setOf(EntryType.PROVENTO)) { it.valor },
    )
}
