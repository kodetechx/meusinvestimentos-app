package com.kodetech.investimentos.domain.portfolio

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.Cupom
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import com.kodetech.investimentos.domain.valuation.VariableIncome
import com.kodetech.investimentos.domain.yield.MonthlyYield
import com.kodetech.investimentos.domain.yield.monthlyYield
import com.kodetech.investimentos.domain.yield.observeIncome
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** INV-BR-35 for one asset and month, with INV-BR-34's "parcial" flag. */
data class AssetMonthYield(val asset: Asset, val month: YearMonth, val yield: MonthlyYield, val parcial: Boolean)

/** The portfolio's month (INV-RF06.1): sum of R$ yields, % over the sum of bases. */
data class PortfolioMonth(val month: YearMonth, val assets: List<AssetMonthYield>, val parcial: Boolean) {
    val rendimento: BigDecimal get() = assets.fold(BigDecimal.ZERO) { a, y -> a + y.yield.rendimento }
    val base: BigDecimal get() = assets.fold(BigDecimal.ZERO) { a, y -> a + y.yield.base }
    val pct: BigDecimal? get() = if (base.signum() == 0) null else rendimento.divide(base, MC).multiply(HUNDRED)
    val proventos: BigDecimal get() = assets.fold(BigDecimal.ZERO) { a, y -> a + y.yield.proventos }
    val valorizacao: BigDecimal get() = rendimento - proventos
}

/**
 * INV-BR-34: a month is "parcial" when the asset was held at the start or the end of it and the value there
 * has no stored price, quota or indicator (it falls back to cost or the last entry's price).
 */
fun Valuator.monthYield(a: Asset, entries: List<Entry>, month: YearMonth, today: LocalDate): AssetMonthYield {
    val y = monthlyYield(entries, month, today) { d -> valueAt(a, entries, d) }
    val ends = listOf(month.atDay(1).minusDays(1), minOf(month.atEndOfMonth(), today))
    val parcial = ends.any { d ->
        val upTo = entries.filter { !it.data.isAfter(d) }
        upTo.isNotEmpty() && value(a, upTo, d).let { it.open && it.semDados }
    }
    return AssetMonthYield(a, month, y, parcial)
}

/** Every asset that existed in or before [month] (sold-out ones still count in the month they were sold). */
fun Valuator.portfolioMonth(assets: List<Asset>, entriesByAsset: Map<String, List<Entry>>, month: YearMonth, today: LocalDate): PortfolioMonth {
    val end = minOf(month.atEndOfMonth(), today)
    val ys = assets.mapNotNull { a ->
        val es = entriesByAsset[a.id].orEmpty()
        if (es.none { !it.data.isAfter(end) }) return@mapNotNull null
        val y = monthYield(a, es, month, today)
        // an asset closed before the month and untouched in it adds nothing
        if (y.yield.vIni.signum() == 0 && y.yield.vFim.signum() == 0 && y.yield.aportes.signum() == 0 &&
            y.yield.retiradas.signum() == 0 && y.yield.proventos.signum() == 0) null else y
    }.sortedByDescending { it.yield.rendimento }
    return PortfolioMonth(month, ys, ys.any { it.parcial })
}

/** INV-BR-38: a card on the Rendimentos tab; nothing is recorded without the user's confirmation. */
data class IncomeReminder(val asset: Asset, val month: YearMonth, val suggested: BigDecimal?, val coupon: Boolean)

/**
 * INV-BR-38. Monthly payers (declared or observed) without income in the current month by the 20th, and
 * semiannual coupon assets in a coupon month from the coupon day on. [dismissed]: "Não pagou este mês" (asset id, month).
 */
fun incomeReminders(
    assets: List<Asset>,
    entriesByAsset: Map<String, List<Entry>>,
    today: LocalDate,
    dismissed: Set<Pair<String, YearMonth>>,
): List<IncomeReminder> {
    val month = YearMonth.from(today)
    return assets.mapNotNull { a ->
        val es = entriesByAsset[a.id].orEmpty()
        if (es.isEmpty() || !isOpen(a, es) || (a.id to month) in dismissed) return@mapNotNull null
        if (es.any { it.tipo == EntryType.PROVENTO && YearMonth.from(it.data) == month }) return@mapNotNull null
        val coupon = a.cupom == Cupom.SEMIANNUAL && a.vencimento?.let { v ->
            (month.monthValue - v.monthValue) % 6 == 0 && today.dayOfMonth >= minOf(v.dayOfMonth, month.lengthOfMonth())
        } == true
        val monthly = (a.declaredProfile == IncomeProfile.PAGA_TODO_MES || observeIncome(es, today).profile == IncomeProfile.PAGA_TODO_MES) &&
            today.dayOfMonth >= 20
        when {
            coupon -> IncomeReminder(a, month, null, coupon = true)
            monthly -> IncomeReminder(a, month, suggestedIncome(es, today), coupon = false)
            else -> null
        }
    }
}

/** Last income per unit × units held now (market assets); null when it can't be derived. */
private fun suggestedIncome(es: List<Entry>, today: LocalDate): BigDecimal? {
    val last = es.filter { it.tipo == EntryType.PROVENTO && !it.data.isAfter(today) }.maxWithOrNull(compareBy({ it.data }, { it.criadoEm })) ?: return null
    val qtdThen = VariableIncome.position(es.filter { it.tipo != EntryType.PROVENTO && !it.data.isAfter(last.data) }).qtd
    val qtdNow = VariableIncome.position(es.filter { !it.data.isAfter(today) }).qtd
    if (qtdThen.signum() == 0 || qtdNow.signum() == 0) return last.valor
    return last.valor.divide(qtdThen, MC).multiply(qtdNow, MC)
}
