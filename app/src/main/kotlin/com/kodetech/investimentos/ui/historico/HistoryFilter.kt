package com.kodetech.investimentos.ui.historico

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import java.time.YearMonth

/** INV-RF11.2 filters; null = all. */
data class HistoryFilter(
    val assetId: String? = null,
    val classe: AssetClass? = null,
    val tipo: EntryType? = null,
    val month: YearMonth? = null,
    val query: String = "",
)

data class HistoryRow(val entry: Entry, val asset: Asset)

/** Newest first (the DAO order), grouped by month. */
fun filterHistory(entries: List<Entry>, assets: Map<String, Asset>, f: HistoryFilter): Map<YearMonth, List<HistoryRow>> {
    val q = f.query.trim()
    return entries.asSequence()
        .mapNotNull { e -> assets[e.assetId]?.let { HistoryRow(e, it) } }
        .filter { f.assetId == null || it.asset.id == f.assetId }
        .filter { f.classe == null || it.asset.classe == f.classe }
        .filter { f.tipo == null || it.entry.tipo == f.tipo }
        .filter { f.month == null || YearMonth.from(it.entry.data) == f.month }
        .filter { q.isEmpty() || it.asset.nome.contains(q, ignoreCase = true) || it.asset.codigo.contains(q, ignoreCase = true) }
        .groupBy { YearMonth.from(it.entry.data) }
}

/** INV-RF11.1: out of the pocket "−", into the pocket "+"; balance adjustments and events carry no sign. */
enum class Flow { OUT, IN, NEUTRAL }

val EntryType.flow: Flow
    get() = when (this) {
        EntryType.COMPRA, EntryType.APLICACAO -> Flow.OUT
        EntryType.VENDA, EntryType.RESGATE, EntryType.PROVENTO -> Flow.IN
        EntryType.AJUSTE_SALDO, EntryType.EVENTO -> Flow.NEUTRAL
    }
