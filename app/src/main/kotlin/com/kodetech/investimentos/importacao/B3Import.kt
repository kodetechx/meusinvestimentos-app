package com.kodetech.investimentos.importacao

import com.kodetech.investimentos.data.PortfolioRepository
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

/** What the user confirms before anything is written. [ask]: tickers ending in 11 not in the app yet (FII, ETF or unit). */
data class B3Preview(
    val extract: B3Extract,
    val compras: Int,
    val vendas: Int,
    val codigos: List<String>,
    val from: LocalDate?,
    val to: LocalDate?,
    val known: Map<String, AssetClass>,
    val ask: List<String>,
)

/** [refused]: tickers whose sale the app refused (usually bought before the extract starts, Nov 2019). */
data class B3Result(val imported: Int, val existing: Int, val refused: List<String>)

/** Turns B3 trades into ordinary entries through [PortfolioRepository.save], so every rule of a manual entry applies. */
class B3Importer(private val repo: PortfolioRepository) {

    suspend fun preview(extract: B3Extract): B3Preview {
        val assets = repo.assets.first()
        val codigos = extract.trades.map { it.codigo }.distinct().sorted()
        val known = codigos.mapNotNull { c ->
            (assets.firstOrNull { it.codigo == c && it.classe.isB3Listed }?.classe ?: B3Negociacao.guessClass(c))?.let { c to it }
        }.toMap()
        return B3Preview(
            extract, extract.trades.count { it.tipo == EntryType.COMPRA },
            extract.trades.count { it.tipo == EntryType.VENDA },
            codigos, extract.trades.minOfOrNull { it.data }, extract.trades.maxOfOrNull { it.data }, known, codigos - known.keys,
        )
    }

    /**
     * [classes] covers every ticker (preview.known + the user's answers). A trade already in the app (imported before,
     * or typed by hand: same ticker, day, type and quantity) is skipped, so importing the same file twice is harmless.
     */
    suspend fun import(extract: B3Extract, classes: Map<String, AssetClass>, notes: String): B3Result {
        val assets = repo.assets.first()
        val entries = repo.entries.first()
        var imported = 0
        var existing = 0
        val refused = sortedSetOf<String>()
        val seen = mutableMapOf<String, Int>()
        // a hand-typed entry has no B3 price to match, so each one covers a single trade of that day, type and quantity
        val seenByQty = mutableMapOf<String, Int>()
        // date order, buys first within a day, so a day trade's sale finds its shares
        for (t in extract.trades.sortedWith(compareBy({ it.data }, { it.tipo != EntryType.COMPRA }))) {
            val classe = classes.getValue(t.codigo)
            val key = "${t.data}|${t.tipo}|${t.codigo}|${t.quantidade.stripTrailingZeros().toPlainString()}|${t.preco.stripTrailingZeros().toPlainString()}"
            val n = seen.merge(key, 1, Int::plus)!!
            val nByQty = seenByQty.merge(key.substringBeforeLast('|'), 1, Int::plus)!!
            val id = "b3-" + sha256("$key|$n").take(24)
            val asset = assets.firstOrNull { it.codigo == t.codigo && it.classe == classe }
                ?: Asset(id = UUID.randomUUID().toString(), classe = classe, nome = t.codigo, codigo = t.codigo)
            val typedByHand = entries.count {
                it.assetId == asset.id && !it.id.startsWith("b3-") && it.data == t.data && it.tipo == t.tipo && it.quantidade?.compareTo(t.quantidade) == 0
            } >= nByQty
            if (typedByHand || repo.entry(id) != null) { existing++; continue }
            val e = Entry(id = id, assetId = asset.id, data = t.data, tipo = t.tipo, valor = t.quantidade * t.preco,
                quantidade = t.quantidade, preco = t.preco, notes = notes)
            val r = repo.save(asset, e)
            if (r.error == null) imported++ else refused += t.codigo
        }
        return B3Result(imported, existing, refused.toList())
    }

    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
