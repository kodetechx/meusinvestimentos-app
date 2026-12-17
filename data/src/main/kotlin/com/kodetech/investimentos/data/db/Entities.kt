package com.kodetech.investimentos.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** §8. Enums are stored by name; amounts as exact decimal strings (INV-BR-01). */
@Entity(tableName = "asset", indices = [Index(value = ["classe", "codigo"], unique = true)])
data class AssetEntity(
    @PrimaryKey val id: String,
    val classe: String,
    val nome: String,
    val codigo: String,
    val indexador: String?,
    val taxa: BigDecimal?,
    val vencimento: LocalDate?,
    val emissor: String?,
    val cupom: String,
    /** Null = catalog default; set = "definido por você" (INV-BR-11). Method and quote symbol derive from classe. */
    val incomeProfileOverride: String?,
    val notes: String?,
    val arquivado: Boolean,
    val criadoEm: Instant,
    val atualizadoEm: Instant,
)

@Entity(tableName = "entry", indices = [Index("assetId"), Index("data")])
data class EntryEntity(
    @PrimaryKey val id: String,
    val assetId: String,
    val data: LocalDate,
    val tipo: String,
    val subtipoProvento: String?,
    val subtipoEvento: String?,
    val fator: BigDecimal?,
    val quantidade: BigDecimal?,
    val preco: BigDecimal?,
    val valor: BigDecimal,
    val custos: BigDecimal?,
    val notes: String?,
    val origem: String,
    val criadoEm: Instant,
    val atualizadoEm: Instant,
)

@Entity(tableName = "price_history", primaryKeys = ["symbol", "date"])
data class PriceHistoryEntity(val symbol: String, val source: String, val date: LocalDate, val close: BigDecimal, val fetchedAt: Instant)

@Entity(tableName = "indicator_history", primaryKeys = ["code", "refDate"])
data class IndicatorHistoryEntity(val code: String, val refDate: LocalDate, val value: BigDecimal, val fetchedAt: Instant)

@Entity(tableName = "fund_quota", primaryKeys = ["cnpj", "date"])
/** [estimado]: the fund only publishes subclass rows; the first one is used ([INV-OQ-20]). */
data class FundQuotaEntity(val cnpj: String, val date: LocalDate, val quota: BigDecimal, val estimado: Boolean = false)

@Entity(tableName = "daily_fetch_log", primaryKeys = ["source", "refDate"])
data class DailyFetchLogEntity(val source: String, val refDate: LocalDate, val status: String, val attempts: Int, val finishedAt: Instant?)
