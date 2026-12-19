package com.kodetech.investimentos.domain.valuation

import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.chronological
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import java.math.BigDecimal
import java.time.LocalDate

/** One application growing from [start]; [base] is its amount at [start]. */
data class Lot(val start: LocalDate, val base: BigDecimal, val cost: BigDecimal)

enum class WithdrawalOrder {
    /** INV-BR-23: every lot proportionally. */
    PROPORTIONAL,
    /** INV-BR-31 / [INV-OQ-16]: newest deposits first. */
    NEWEST_FIRST,
}

data class LotState(
    val lots: List<Lot> = emptyList(),
    val custo: BigDecimal = BigDecimal.ZERO,
    val realizado: BigDecimal = BigDecimal.ZERO,
    val proventos: BigDecimal = BigDecimal.ZERO,
    val custoBaixado: BigDecimal = BigDecimal.ZERO,
    val ajustadoEm: LocalDate? = null,
    /** INV-BR-78: titles held when every application carried its quantity (Tesouro Direto); null otherwise. */
    val titulos: BigDecimal? = null,
)

/** Value of a lot-based asset at a date, with honesty flags (INV-R9). */
data class LotValuation(val state: LotState, val valor: BigDecimal, val estimado: Boolean, val semDados: Boolean) {
    val resultado: BigDecimal get() = valor - state.custo + state.proventos + state.realizado
    val resultadoPct: BigDecimal?
        get() {
            val base = if (state.custoBaixado.signum() > 0) state.custo + state.custoBaixado else state.custo
            return if (base.signum() == 0) null else resultado.divide(base, MC).multiply(HUNDRED)
        }
}

/**
 * Fixed income, savings and manual assets (INV-BR-23, -24, -28, -31, -33): applications are lots
 * valued by [curve]; withdrawals remove value by [order]; a balance adjustment replaces all lots.
 */
class LotEngine(private val curve: Curve, private val order: WithdrawalOrder = WithdrawalOrder.PROPORTIONAL) {
    private var estimado = false
    private var semDados = false

    private fun lotValue(l: Lot, at: LocalDate): BigDecimal {
        val f = curve.factor(l.start, at)
        if (f == null) { semDados = true; return l.base } // INV-BR-10: no indicator at all → keep the applied amount
        estimado = estimado || f.estimado
        return l.base.multiply(f.value, MC)
    }

    private fun scale(l: Lot, keep: BigDecimal) = l.copy(base = l.base.multiply(keep, MC), cost = l.cost.multiply(keep, MC))

    fun valueAt(entries: List<Entry>, at: LocalDate): LotValuation {
        estimado = false
        semDados = false
        var s = LotState()
        for (e in entries.chronological()) {
            if (e.data.isAfter(at)) break
            val custos = e.custos ?: BigDecimal.ZERO
            s = when (e.tipo) {
                EntryType.APLICACAO, EntryType.COMPRA -> s.copy(
                    lots = s.lots + Lot(e.data, e.valor, e.valor + custos), custo = s.custo + e.valor + custos,
                    titulos = e.quantidade?.let { q -> if (s.lots.isEmpty()) q else s.titulos?.plus(q) },
                )
                EntryType.RESGATE, EntryType.VENDA -> {
                    val q = e.quantidade
                    val held = s.titulos
                    // INV-BR-78: a sale of titles removes that fraction of every lot, whatever the curve says it is worth
                    if (q != null && held != null && held.signum() > 0) {
                        val f = q.divide(held, MC).min(BigDecimal.ONE)
                        val baixado = s.custo.multiply(f, MC)
                        s.copy(
                            lots = if (f.compareTo(BigDecimal.ONE) == 0) emptyList() else s.lots.map { scale(it, BigDecimal.ONE - f) },
                            custo = s.custo - baixado, realizado = s.realizado + e.valor - baixado,
                            custoBaixado = s.custoBaixado + baixado, titulos = (held - q).max(BigDecimal.ZERO),
                        )
                    } else withdraw(s, e.valor, e.data).copy(titulos = null)
                }
                EntryType.PROVENTO -> {
                    // INV-BR-28: a coupon lowers the curve value by the amount paid
                    val v = s.lots.sumOf { lotValue(it, e.data) }
                    val keep = if (v.signum() == 0) BigDecimal.ONE else BigDecimal.ONE - e.valor.divide(v, MC).min(BigDecimal.ONE)
                    s.copy(lots = s.lots.map { scale(it, keep) }, proventos = s.proventos + e.valor)
                }
                EntryType.AJUSTE_SALDO -> s.copy(lots = listOf(Lot(e.data, e.valor, s.custo)), ajustadoEm = e.data, titulos = null)
                EntryType.EVENTO -> s
            }
        }
        // values computed during the replay of past entries do not make today's value an estimate
        estimado = false
        semDados = false
        val valor = s.lots.sumOf { lotValue(it, at) }
        return LotValuation(s, valor, estimado, semDados)
    }

    private fun withdraw(s: LotState, valor: BigDecimal, date: LocalDate): LotState {
        val values = s.lots.map { lotValue(it, date) }
        val total = values.fold(BigDecimal.ZERO, BigDecimal::add)
        if (total.signum() == 0) return s
        val baixado: BigDecimal
        val newLots: List<Lot>
        when (order) {
            WithdrawalOrder.PROPORTIONAL -> {
                val f = valor.divide(total, MC).min(BigDecimal.ONE)
                baixado = s.custo.multiply(f, MC)
                newLots = s.lots.map { scale(it, BigDecimal.ONE - f) }
            }
            WithdrawalOrder.NEWEST_FIRST -> {
                var left = valor
                var b = BigDecimal.ZERO
                val out = s.lots.toMutableList()
                for (i in out.indices.reversed()) {
                    if (left.signum() <= 0) break
                    val v = values[i]
                    if (v.signum() == 0) continue
                    val take = left.min(v)
                    val frac = take.divide(v, MC)
                    b += out[i].cost.multiply(frac, MC)
                    out[i] = scale(out[i], BigDecimal.ONE - frac)
                    left -= take
                }
                // after a balance adjustment lot costs no longer add up to custo; keep cost proportional to value then
                baixado = if (s.ajustadoEm != null) s.custo.multiply(valor.divide(total, MC).min(BigDecimal.ONE), MC) else b
                newLots = out
            }
        }
        return s.copy(
            lots = newLots.filter { it.base.signum() > 0 },
            custo = s.custo - baixado,
            realizado = s.realizado + valor - baixado,
            custoBaixado = s.custoBaixado + baixado,
        )
    }
}

private fun <T> List<T>.sumOf(f: (T) -> BigDecimal): BigDecimal = fold(BigDecimal.ZERO) { a, x -> a.add(f(x), MC) }

/** INV-BR-78: Tesouro titles held on [at], or null when the applications carry no quantity (value rule applies). */
fun titlesHeld(entries: List<Entry>, at: LocalDate): BigDecimal? = LotEngine(FLAT_CURVE).valueAt(entries, at).state.titulos
