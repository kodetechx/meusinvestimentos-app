package com.kodetech.investimentos.domain.valuation

import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.entries.chronological
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import java.math.BigDecimal
import java.time.LocalDate

/** Accumulators of INV-BR-19 for a market-quoted asset. */
data class Position(
    val qtd: BigDecimal = BigDecimal.ZERO,
    val custo: BigDecimal = BigDecimal.ZERO,
    val realizado: BigDecimal = BigDecimal.ZERO,
    val proventos: BigDecimal = BigDecimal.ZERO,
    /** Cost written off by sales (denominator of resultado% when there are sales, INV-BR-21). */
    val custoBaixado: BigDecimal = BigDecimal.ZERO,
) {
    val precoMedio: BigDecimal get() = if (qtd.signum() == 0) BigDecimal.ZERO else custo.divide(qtd, MC)
}

/** Current price with its provenance (INV-BR-10, INV-BR-20). [date] is null when no close exists. */
data class Price(val value: BigDecimal, val date: LocalDate?, val semCotacao: Boolean)

object VariableIncome {
    /** INV-BR-19 / INV-BR-19a. */
    fun position(entries: List<Entry>): Position {
        var p = Position()
        for (e in entries.chronological()) {
            val custos = e.custos ?: BigDecimal.ZERO
            p = when (e.tipo) {
                EntryType.COMPRA -> p.copy(qtd = p.qtd + e.quantidade!!, custo = p.custo + e.valor + custos)
                EntryType.VENDA -> {
                    val q = e.quantidade!!
                    val baixado = p.precoMedio.multiply(q, MC)
                    p.copy(
                        qtd = p.qtd - q,
                        custo = p.custo - baixado,
                        realizado = p.realizado + (e.valor - custos) - baixado,
                        custoBaixado = p.custoBaixado + baixado,
                    )
                }
                EntryType.PROVENTO -> p.copy(proventos = p.proventos + e.valor)
                EntryType.EVENTO -> when (e.subtipoEvento) {
                    EventKind.BONIFICACAO -> p.copy(qtd = p.qtd + e.quantidade!!, custo = p.custo + e.valor)
                    else -> p.copy(qtd = p.qtd.multiply(e.fator!!, MC))
                }
                else -> p
            }
        }
        return p
    }

    /** INV-BR-20: latest stored close, else the last entry's unit price ("sem cotação"). */
    fun currentPrice(closes: DatedSeries, at: LocalDate, entries: List<Entry>): Price? {
        closes.at(at)?.let { return Price(it.value, it.date, false) }
        val last = entries.chronological().lastOrNull { !it.data.isAfter(at) && it.preco != null } ?: return null
        return Price(last.preco!!, null, true)
    }

    fun valorAtual(p: Position, price: BigDecimal): BigDecimal = p.qtd.multiply(price, MC)

    /** INV-BR-21. */
    fun resultado(p: Position, price: BigDecimal): BigDecimal = valorAtual(p, price) - p.custo + p.proventos + p.realizado

    fun resultadoPct(p: Position, price: BigDecimal): BigDecimal? {
        val base = if (p.custoBaixado.signum() > 0) p.custo + p.custoBaixado else p.custo
        return if (base.signum() == 0) null else resultado(p, price).divide(base, MC).multiply(HUNDRED)
    }

    /** INV-BR-22: % change between the last two sessions' closes. */
    fun sessionChangePct(lastClose: BigDecimal, previousClose: BigDecimal): BigDecimal =
        (lastClose.divide(previousClose, MC) - BigDecimal.ONE).multiply(HUNDRED)

    /** INV-BR-22: R$ change in the last session = valorAtual × var ÷ (100 + var). */
    fun sessionChangeValue(valorAtual: BigDecimal, pct: BigDecimal): BigDecimal =
        valorAtual.multiply(pct).divide(HUNDRED + pct, MC)

    /** INV-BR-19a: a jump over 40% suggests an unrecorded split or reverse split. */
    fun isSuspiciousJump(lastClose: BigDecimal, previousClose: BigDecimal): Boolean =
        (lastClose.divide(previousClose, MC) - BigDecimal.ONE).abs() > BigDecimal("0.40")
}
