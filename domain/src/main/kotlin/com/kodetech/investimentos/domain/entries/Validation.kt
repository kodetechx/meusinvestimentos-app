package com.kodetech.investimentos.domain.entries

import java.math.BigDecimal
import java.time.LocalDate

sealed interface EntryError {
    /** "A data não pode ser futura". */
    data object FutureDate : EntryError
    data class NotPositive(val field: String) : EntryError
    /** "Você tem 8 cotas de KNRI11 em 12/12/2026". */
    data class Oversold(val available: BigDecimal, val date: LocalDate) : EntryError
    /** An edit or delete would make a later sale invalid; names that sale. */
    data class BreaksLaterSale(val sale: Entry, val available: BigDecimal) : EntryError
    /** INV-BR-15: a withdrawal larger than the estimated value on its date; [available] in R$. */
    data class OverWithdrawn(val available: BigDecimal, val date: LocalDate) : EntryError
}

/** INV-BR-14 for a single entry. */
fun validateEntry(e: Entry, today: LocalDate): EntryError? {
    if (e.data.isAfter(today)) return EntryError.FutureDate
    val zeroAllowed = e.tipo == EntryType.EVENTO
    if (if (zeroAllowed) e.valor.signum() < 0 else e.valor.signum() <= 0) return EntryError.NotPositive("valor")
    e.quantidade?.let { if (it.signum() <= 0) return EntryError.NotPositive("quantidade") }
    e.preco?.let { if (it.signum() <= 0) return EntryError.NotPositive("preco") }
    e.custos?.let { if (it.signum() < 0) return EntryError.NotPositive("custos") }
    e.fator?.let { if (it.signum() <= 0) return EntryError.NotPositive("fator") }
    return null
}

/** Quantity held right after each entry; returns the first sale that exceeds what is held, with the amount available. */
private fun firstOversale(entries: List<Entry>): Pair<Entry, BigDecimal>? {
    var qtd = BigDecimal.ZERO
    for (e in entries.chronological()) {
        when (e.tipo) {
            EntryType.COMPRA -> qtd += e.quantidade ?: BigDecimal.ZERO
            EntryType.VENDA -> {
                val q = e.quantidade ?: BigDecimal.ZERO
                if (q > qtd) return e to qtd
                qtd -= q
            }
            EntryType.EVENTO -> qtd = when (e.subtipoEvento) {
                EventKind.BONIFICACAO -> qtd + (e.quantidade ?: BigDecimal.ZERO)
                else -> qtd * (e.fator ?: BigDecimal.ONE)
            }
            else -> {}
        }
    }
    return null
}

/**
 * INV-BR-15 for market-quoted assets: [after] is the asset's whole timeline once the change is applied;
 * [changed] is the entry being saved (null for a delete).
 */
fun checkTimeline(after: List<Entry>, changed: Entry?): EntryError? {
    val (sale, available) = firstOversale(after) ?: return null
    return if (changed != null && sale.id == changed.id) EntryError.Oversold(available, sale.data)
    else EntryError.BreaksLaterSale(sale, available)
}
