package com.kodetech.investimentos.importacao

import com.kodetech.investimentos.data.PortfolioRepository
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

/**
 * What the user confirms before anything is written. [ask]: tickers ending in 11 not in the app yet (FII, ETF or unit).
 * [novas]: fixed-income products not in the app yet, by code: their rate and maturity are asked (INV-BR-75).
 */
data class B3Preview(
    val extract: B3Extract,
    val compras: Int,
    val vendas: Int,
    val codigos: List<String>,
    val from: LocalDate?,
    val to: LocalDate?,
    val known: Map<String, AssetClass>,
    val ask: List<String>,
    val tesouroAplicacoes: Int = 0,
    val tesouroResgates: Int = 0,
    val rendaFixaAplicacoes: Int = 0,
    val proventos: Int = 0,
    val novas: Map<String, B3RendaFixa> = emptyMap(),
) {
    /** INV-BR-71: Movimentação trades enter on their settlement date. */
    val liquidacao: Boolean get() = extract.layout == B3Layout.MOVIMENTACAO && compras + vendas > 0
}

/**
 * INV-BR-77. [refused]: assets whose entry a rule refused (usually a sale bought before the extract starts);
 * [skipped]: fixed-income products the user chose to skip; [ignored]: rows of the file that are not imported.
 */
data class B3Result(
    val imported: Int,
    val existing: Int,
    val refused: List<String>,
    val skipped: List<String> = emptyList(),
    val ignored: Int = 0,
)

/** Turns B3 rows into ordinary entries through [PortfolioRepository.save], so every rule of a manual entry applies. */
class B3Importer(private val repo: PortfolioRepository, private val cal: BusinessCalendar = BusinessCalendar()) {

    suspend fun preview(extract: B3Extract): B3Preview {
        val assets = repo.assets.first()
        val listed = extract.trades.filter { it.fixa == null }
        val codigos = listed.map { it.codigo }.distinct().sorted()
        val known = codigos.mapNotNull { c ->
            (assets.firstOrNull { it.codigo == c && it.classe.isB3Listed }?.classe ?: B3Negociacao.guessClass(c))?.let { c to it }
        }.toMap()
        val fixed = extract.trades.filter { it.fixa != null }
        fun count(tipo: EntryType, tesouro: Boolean) = fixed.count { it.tipo == tipo && (it.fixa!!.classe == AssetClass.TESOURO) == tesouro }
        return B3Preview(
            extract, listed.count { it.tipo == EntryType.COMPRA }, listed.count { it.tipo == EntryType.VENDA },
            codigos, extract.trades.minOfOrNull { it.data }, extract.trades.maxOfOrNull { it.data }, known, codigos - known.keys,
            tesouroAplicacoes = count(EntryType.APLICACAO, true), tesouroResgates = count(EntryType.RESGATE, true),
            rendaFixaAplicacoes = count(EntryType.APLICACAO, false), proventos = extract.trades.count { it.tipo == EntryType.PROVENTO },
            novas = fixed.filter { t -> assets.none { it.classe == t.fixa!!.classe && it.codigo == t.codigo } }
                .associate { it.codigo to it.fixa!! },
        )
    }

    /**
     * [classes] covers every listed ticker (preview.known + the user's answers). [fixas]: the user's answer for each
     * code of preview.novas, an asset with its rate and maturity, or null for "Pular este ativo".
     * INV-BR-72: a row already in the app is skipped, so importing a file twice, both layouts, or a file after
     * typing the same operation by hand adds nothing.
     */
    suspend fun import(extract: B3Extract, classes: Map<String, AssetClass>, notes: String, fixas: Map<String, Asset?> = emptyMap()): B3Result {
        val assets = repo.assets.first()
        // each existing entry covers one row only: it leaves this list when a row matches it
        val unmatched = repo.entries.first().toMutableList()
        val layout = if (extract.layout == B3Layout.NEGOCIACAO) "neg" else "mov"
        var imported = 0
        var existing = 0
        val refused = sortedSetOf<String>()
        val skipped = sortedSetOf<String>()
        val seen = mutableMapOf<String, Int>()
        // INV-BR-73: date order; within a day buys and applications, then income, then sales and withdrawals
        val order = compareBy<B3Trade>({ it.data }, { rank(it.tipo) })
        for (t in extract.trades.sortedWith(order)) {
            val asset = when (val f = t.fixa) {
                null -> {
                    val classe = classes.getValue(t.codigo)
                    assets.firstOrNull { it.codigo == t.codigo && it.classe == classe }
                        ?: Asset(id = UUID.randomUUID().toString(), classe = classe, nome = t.codigo, codigo = t.codigo)
                }
                else -> assets.firstOrNull { it.codigo == t.codigo && it.classe == f.classe } ?: fixas[t.codigo]
            }
            if (asset == null) { skipped += t.fixa!!.nome; continue }
            val key = listOf(layout, t.data, t.tipo, t.codigo, plain(t.quantidade), plain(t.preco), plain(t.valor)).joinToString("|")
            val n = seen.merge(key, 1, Int::plus)!!
            val id = "b3-" + sha256("$key|$n").take(24)
            val match = unmatched.firstOrNull { it.id == id } ?: unmatched.firstOrNull { same(it, asset, t) }
            if (match != null) { unmatched.remove(match); existing++; continue }
            val e = Entry(id = id, assetId = asset.id, data = t.data, tipo = t.tipo, valor = t.valor,
                quantidade = t.quantidade, preco = t.preco, subtipoProvento = t.provento, notes = notes)
            if (repo.save(asset, e).error == null) imported++ else refused += asset.nome
        }
        return B3Result(imported, existing, refused.toList(), skipped.toList(), extract.ignored)
    }

    /**
     * Trades: same quantity and price within 3 business days, so a Negociação row (trade date) and a Movimentação row
     * (settlement date, INV-BR-71) are the same trade, in either order. Everything else: same date and value.
     */
    private fun same(e: Entry, asset: Asset, t: B3Trade): Boolean {
        if (e.assetId != asset.id || e.tipo != t.tipo) return false
        if (t.tipo != EntryType.COMPRA && t.tipo != EntryType.VENDA) return e.data == t.data && e.valor.compareTo(t.valor) == 0
        val (a, b) = if (e.data.isAfter(t.data)) t.data to e.data else e.data to t.data
        return e.quantidade?.compareTo(t.quantidade) == 0 && e.preco?.compareTo(t.preco) == 0 && cal.businessDaysBetween(a, b) <= 3
    }

    private fun rank(t: EntryType) = when (t) {
        EntryType.COMPRA, EntryType.APLICACAO -> 0
        EntryType.PROVENTO -> 1
        else -> 2
    }

    private fun plain(v: BigDecimal?) = v?.stripTrailingZeros()?.toPlainString().orEmpty()

    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
