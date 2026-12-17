package com.kodetech.investimentos.ui.cotacoes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.data.db.DailyFetchLogEntity
import com.kodetech.investimentos.data.market.UpdateReport
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.portfolio.annualFromDaily
import com.kodetech.investimentos.domain.portfolio.ipca12m
import com.kodetech.investimentos.domain.portfolio.isOpen
import com.kodetech.investimentos.domain.portfolio.isStale
import com.kodetech.investimentos.domain.valuation.VariableIncome
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate

/** One of the user's market assets: last close, its session date and the change from the previous close. */
data class QuoteRow(val asset: Asset, val close: BigDecimal?, val date: LocalDate?, val changePct: BigDecimal?, val stale: Boolean)

enum class IndicatorKind { CDI, SELIC, IPCA_12M, POUPANCA }

/** An indicator value with the date it refers to. */
data class IndicatorRow(val kind: IndicatorKind, val value: BigDecimal, val date: LocalDate)

data class QuotesState(
    val quotes: List<QuoteRow>,
    val indicators: List<IndicatorRow>,
    /** Latest log per source. */
    val sources: List<DailyFetchLogEntity>,
    val holdsAnything: Boolean,
)

/** §10.12 Cotações: only the user's own assets and the indicators they use (D10). */
class QuotesViewModel(private val app: InvestimentosApp) : ViewModel() {
    private val market = app.database.market()

    val state = combine(app.portfolio.assets, app.portfolio.entries, market.observePrices(), market.observeIndicators(), market.observeLogs()) {
            assets, entries, prices, indicators, logs ->
        val today = today(app.clock)
        val byAsset = entries.groupBy { it.assetId }
        val held = assets.filter { isOpen(it, byAsset[it.id].orEmpty()) }
        val pricesBySymbol = prices.groupBy { it.symbol }
        val quotes = held.filter { it.quoteSymbol != null }.sortedBy { it.nome }.map { a ->
            val series = pricesBySymbol[a.quoteSymbol].orEmpty() // ordered by date
            val last = series.lastOrNull()
            val prev = series.dropLast(1).lastOrNull()
            QuoteRow(
                asset = a,
                close = last?.close,
                date = last?.date,
                changePct = if (last != null && prev != null) VariableIncome.sessionChangePct(last.close, prev.close) else null,
                stale = last != null && a.classe != AssetClass.CRIPTO && isStale(last.date, today, app.calendar),
            )
        }
        val ind = indicators.groupBy { it.code }
        val used = buildSet {
            held.forEach { a ->
                when {
                    a.classe == AssetClass.POUPANCA -> add(IndicatorKind.POUPANCA)
                    a.indexador == Indexador.CDI -> add(IndicatorKind.CDI)
                    a.indexador == Indexador.SELIC -> add(IndicatorKind.SELIC)
                    a.indexador == Indexador.IPCA -> add(IndicatorKind.IPCA_12M)
                }
            }
        }
        val rows = IndicatorKind.entries.filter { it in used }.mapNotNull { k ->
            when (k) {
                IndicatorKind.CDI -> ind["CDI_D"]?.lastOrNull()?.let { IndicatorRow(k, annualFromDaily(it.value), it.refDate) }
                IndicatorKind.SELIC -> ind["SELIC_D"]?.lastOrNull()?.let { IndicatorRow(k, annualFromDaily(it.value), it.refDate) }
                IndicatorKind.IPCA_12M -> ind["IPCA_M"]?.let { l -> ipca12m(l.map { it.value })?.let { IndicatorRow(k, it, l.last().refDate) } }
                // the latest rate already credited on an anniversary (SGS 195 keyed by dataFim)
                IndicatorKind.POUPANCA -> ind["POUP_195"]?.lastOrNull { !it.refDate.isAfter(today) }?.let { IndicatorRow(k, it.value, it.refDate) }
            }
        }
        QuotesState(quotes, rows, logs.groupBy { it.source }.map { it.value.first() }.sortedBy { it.source }, held.isNotEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var updating by mutableStateOf(false)
        private set
    var lastReport by mutableStateOf<UpdateReport?>(null)
        private set

    init {
        // a new or removed holding can make a source pending again, so "Já atualizado" no longer holds
        viewModelScope.launch { app.portfolio.entries.drop(1).collect { lastReport = null } }
    }

    /** "Atualizar agora": only sources still pending for the day (INV-BR-40). */
    fun refresh() {
        if (updating) return
        updating = true
        viewModelScope.launch {
            lastReport = runCatching { app.updateMarket() }.getOrNull()
            updating = false
        }
    }
}
