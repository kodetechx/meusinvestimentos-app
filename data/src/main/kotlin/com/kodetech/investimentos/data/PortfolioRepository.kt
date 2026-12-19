package com.kodetech.investimentos.data

import androidx.room.withTransaction
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.db.AssetEntity
import com.kodetech.investimentos.data.db.EntryEntity
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Cupom
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.assets.ValuationMethod
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryError
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.entries.Origem
import com.kodetech.investimentos.domain.entries.ProventoKind
import com.kodetech.investimentos.domain.entries.checkTimeline
import com.kodetech.investimentos.domain.entries.validateEntry
import com.kodetech.investimentos.domain.valuation.titlesHeld
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant

/** Result of saving or deleting: null error = done. */
data class SaveResult(val error: EntryError? = null, val asset: Asset? = null)

/** Entries are the source of truth (INV-BR-03); every write is validated in one transaction. */
class PortfolioRepository(private val db: AppDatabase, private val clock: Clock) {
    val assets: Flow<List<Asset>> = db.assets().observeAll().map { l -> l.map { it.toDomain() } }
    val entries: Flow<List<Entry>> = db.entries().observeAll().map { l -> l.map { it.toDomain() } }

    suspend fun findAsset(classe: AssetClass, codigo: String): Asset? = db.assets().byCode(classe.name, codigo)?.toDomain()
    suspend fun asset(id: String): Asset? = db.assets().byId(id)?.toDomain()
    suspend fun entry(id: String): Entry? = db.entries().byId(id)?.toDomain()

    /**
     * Saves [entry] for [asset] (created if new, matched by class + code). INV-BR-14 and INV-BR-15.
     * shortcut: a withdrawal is checked against the value on its own date only; editing an earlier application
     * so that a later withdrawal exceeds the value is not refused (the share timeline is). Extend if users hit it.
     */
    suspend fun save(asset: Asset, entry: Entry): SaveResult = db.withTransaction {
        validateEntry(entry, today(clock))?.let { return@withTransaction SaveResult(it) }
        val existing = db.assets().byCode(asset.classe.name, asset.codigo)?.toDomain()
        val stored = if (existing != null && existing.id != asset.id) {
            asset.copy(id = existing.id, criadoEm = existing.criadoEm)
        } else asset
        val now = clock.instant()
        // a new entry gets its creation time before the timeline check, so it sorts after same-day entries
        val e = entry.copy(assetId = stored.id, criadoEm = if (entry.criadoEm == Instant.EPOCH) now else entry.criadoEm)
        if (stored.method == ValuationMethod.MARKET_QUOTE) {
            val timeline = db.entries().forAsset(stored.id).map { it.toDomain() }.filter { it.id != e.id } + e
            checkTimeline(timeline, e)?.let { return@withTransaction SaveResult(it) }
        }
        // INV-BR-15: a withdrawal may not exceed the estimated value on its date (otherwise the excess shows as profit)
        if (e.tipo == EntryType.RESGATE && stored.method != ValuationMethod.MARKET_QUOTE) {
            val prior = db.entries().forAsset(stored.id).map { it.toDomain() }.filter { it.id != e.id && !it.data.isAfter(e.data) }
            // INV-BR-78: a Tesouro sale of titles is checked in titles; its market price may be above the curve estimate
            val held = if (stored.method == ValuationMethod.INDEXER_CURVE && e.quantidade != null) titlesHeld(prior, e.data) else null
            if (held != null) {
                if (e.quantidade!! > held) return@withTransaction SaveResult(EntryError.Oversold(held, e.data))
            } else {
                val available = Valuator(BusinessCalendar(), MarketRepository(db).current()).value(stored, prior, e.data).valor
                    .setScale(2, java.math.RoundingMode.HALF_EVEN)
                if (e.valor > available) return@withTransaction SaveResult(EntryError.OverWithdrawn(available, e.data))
            }
        }
        // an edit that moves the entry to another asset must not break a sale of the old one
        val before = db.entries().byId(e.id)?.toDomain()
        if (before != null && before.assetId != e.assetId) {
            val old = db.assets().byId(before.assetId)?.toDomain()
            if (old?.method == ValuationMethod.MARKET_QUOTE) {
                val rest = db.entries().forAsset(old.id).map { it.toDomain() }.filter { it.id != e.id }
                checkTimeline(rest, null)?.let { return@withTransaction SaveResult(it) }
            }
        }
        db.assets().upsert(stored.toEntity(now))
        db.entries().upsert(e.toEntity(now))
        SaveResult(asset = stored)
    }

    /** INV-BR-15/17: refuses a delete that would break a later sale; returns the deleted entry for undo. */
    suspend fun delete(id: String): Pair<EntryError?, Entry?> = db.withTransaction {
        val e = db.entries().byId(id)?.toDomain() ?: return@withTransaction null to null
        val asset = db.assets().byId(e.assetId)!!.toDomain()
        if (asset.method == ValuationMethod.MARKET_QUOTE) {
            val rest = db.entries().forAsset(e.assetId).map { it.toDomain() }.filter { it.id != id }
            checkTimeline(rest, null)?.let { return@withTransaction it to null }
        }
        db.entries().delete(id)
        null to e
    }

    /** "Desfazer": puts the entry back exactly as it was (same id and criadoEm). */
    suspend fun restore(e: Entry) = db.entries().upsert(e.toEntity(clock.instant()))

    /** "Editar ativo": class and code stay (they identify the asset); name, rate, maturity, profile, notes change. */
    suspend fun updateAsset(a: Asset) {
        val old = db.assets().byId(a.id) ?: return
        db.assets().upsert(a.copy(classe = AssetClass.valueOf(old.classe), codigo = old.codigo, criadoEm = old.criadoEm).toEntity(clock.instant()))
    }
}

fun AssetEntity.toDomain() = Asset(
    id = id, classe = AssetClass.valueOf(classe), nome = nome, codigo = codigo,
    indexador = indexador?.let(Indexador::valueOf), taxa = taxa, vencimento = vencimento, emissor = emissor,
    cupom = Cupom.valueOf(cupom), profileOverride = incomeProfileOverride?.let(IncomeProfile::valueOf),
    notes = notes, arquivado = arquivado, criadoEm = criadoEm,
)

fun Asset.toEntity(now: java.time.Instant) = AssetEntity(
    id = id, classe = classe.name, nome = nome, codigo = codigo, indexador = indexador?.name, taxa = taxa,
    vencimento = vencimento, emissor = emissor, cupom = cupom.name, incomeProfileOverride = profileOverride?.name,
    notes = notes, arquivado = arquivado, criadoEm = if (criadoEm == java.time.Instant.EPOCH) now else criadoEm, atualizadoEm = now,
)

fun EntryEntity.toDomain() = Entry(
    id = id, assetId = assetId, data = data, tipo = EntryType.valueOf(tipo), valor = valor, quantidade = quantidade,
    preco = preco, custos = custos, subtipoProvento = subtipoProvento?.let(ProventoKind::valueOf),
    subtipoEvento = subtipoEvento?.let(EventKind::valueOf), fator = fator, notes = notes,
    origem = Origem.valueOf(origem), criadoEm = criadoEm,
)

fun Entry.toEntity(now: java.time.Instant) = EntryEntity(
    id = id, assetId = assetId, data = data, tipo = tipo.name, subtipoProvento = subtipoProvento?.name,
    subtipoEvento = subtipoEvento?.name, fator = fator, quantidade = quantidade, preco = preco, valor = valor,
    custos = custos, notes = notes, origem = origem.name,
    criadoEm = if (criadoEm == java.time.Instant.EPOCH) now else criadoEm, atualizadoEm = now,
)
