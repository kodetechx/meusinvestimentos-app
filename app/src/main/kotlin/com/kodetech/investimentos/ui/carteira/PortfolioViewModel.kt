package com.kodetech.investimentos.ui.carteira

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.portfolio.AssetValuation
import com.kodetech.investimentos.domain.portfolio.PortfolioSummary
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.summarize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Everything Carteira, Ativos and the asset detail show, valued once per data change (§10.8, §10.9). */
data class PortfolioState(
    val today: LocalDate,
    val valuator: Valuator,
    /** Every asset with entries, open or closed. */
    val valuations: List<AssetValuation>,
    val entriesByAsset: Map<String, List<Entry>>,
    val summary: PortfolioSummary,
) {
    val open get() = valuations.filter { it.open }
}

/** Values every held asset once; shared by the screens and the widget. */
fun portfolioState(assets: List<com.kodetech.investimentos.domain.assets.Asset>, entries: List<Entry>, md: com.kodetech.investimentos.domain.portfolio.MarketData,
                   today: LocalDate, calendar: com.kodetech.investimentos.domain.calendar.BusinessCalendar): PortfolioState {
    val valuator = Valuator(calendar, md)
    val byAsset = entries.groupBy { it.assetId }
    val vs = assets.filter { byAsset.containsKey(it.id) }.map { valuator.value(it, byAsset.getValue(it.id), today) }
    return PortfolioState(today, valuator, vs, byAsset, summarize(vs, byAsset, valuator, today))
}

class PortfolioViewModel(private val app: InvestimentosApp) : ViewModel() {
    val state = combine(app.portfolio.assets, app.portfolio.entries, app.market.marketData) { assets, entries, md ->
        portfolioState(assets, entries, md, today(app.clock), app.calendar)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** "Editar ativo" (INV-RF09.3): name, rate, maturity, declared profile. */
    fun saveAsset(a: Asset) { viewModelScope.launch { app.portfolio.updateAsset(a) } }
}
