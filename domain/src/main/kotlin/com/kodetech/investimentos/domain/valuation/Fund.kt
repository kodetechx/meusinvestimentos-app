package com.kodetech.investimentos.domain.valuation

import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.chronological
import com.kodetech.investimentos.domain.money.MC
import java.math.BigDecimal
import java.time.LocalDate

data class FundValuation(
    val cotas: BigDecimal,
    val custo: BigDecimal,
    val realizado: BigDecimal,
    val proventos: BigDecimal,
    val custoBaixado: BigDecimal,
    val valor: BigDecimal,
    /** Date of the quota used; null = no quota at all (value falls back to cost, INV-BR-10). */
    val quotaDate: LocalDate?,
)

/** INV-BR-32: quotas from the CVM quota of each date unless the user typed them. */
object FundValuationRule {
    fun valueAt(entries: List<Entry>, quotas: DatedSeries, at: LocalDate): FundValuation {
        var cotas = BigDecimal.ZERO
        var custo = BigDecimal.ZERO
        var realizado = BigDecimal.ZERO
        var proventos = BigDecimal.ZERO
        var baixado = BigDecimal.ZERO
        fun cotasFor(e: Entry): BigDecimal? = e.quantidade ?: quotas.at(e.data)?.let { e.valor.divide(it.value, MC) }
        for (e in entries.chronological()) {
            if (e.data.isAfter(at)) break
            when (e.tipo) {
                EntryType.APLICACAO -> { cotas += cotasFor(e) ?: BigDecimal.ZERO; custo += e.valor + (e.custos ?: BigDecimal.ZERO) }
                EntryType.RESGATE -> {
                    val q = (cotasFor(e) ?: BigDecimal.ZERO).min(cotas)
                    val f = if (cotas.signum() == 0) BigDecimal.ZERO else q.divide(cotas, MC)
                    val b = custo.multiply(f, MC)
                    cotas -= q; custo -= b; baixado += b; realizado += e.valor - b
                }
                EntryType.AJUSTE_SALDO -> quotas.at(e.data)?.let { cotas = e.valor.divide(it.value, MC) }
                EntryType.PROVENTO -> proventos += e.valor
                else -> {}
            }
        }
        val q = quotas.at(at)
        val valor = if (q == null) custo else cotas.multiply(q.value, MC)
        return FundValuation(cotas, custo, realizado, proventos, baixado, valor, q?.date)
    }
}
