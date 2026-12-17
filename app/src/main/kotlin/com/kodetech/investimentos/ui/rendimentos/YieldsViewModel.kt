package com.kodetech.investimentos.ui.rendimentos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.data.market.DailyUpdate
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.portfolio.IncomeMonth
import com.kodetech.investimentos.domain.portfolio.IncomeReminder
import com.kodetech.investimentos.domain.portfolio.incomeByMonth
import com.kodetech.investimentos.domain.portfolio.lastMonths
import com.kodetech.investimentos.domain.portfolio.PortfolioMonth
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.incomeReminders
import com.kodetech.investimentos.domain.portfolio.portfolioMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class YieldsState(
    val month: PortfolioMonth,
    val isCurrent: Boolean,
    val firstMonth: YearMonth,
    /** INV-RF06.1 "até o pregão de 15/12" for the current month. */
    val lastSession: LocalDate?,
    val reminders: List<IncomeReminder>,
    val holdsAnything: Boolean,
    /** §10.10: the last 12 months (oldest first) and the income in them by asset. */
    val history: List<PortfolioMonth>,
    val income: List<IncomeMonth>,
)

/** §10.6 Rendimentos tab. */
class YieldsViewModel(private val app: InvestimentosApp) : ViewModel() {
    val selected = MutableStateFlow(YearMonth.from(today(app.clock)))

    val state = combine(app.portfolio.assets, app.portfolio.entries, app.market.marketData, app.settings.settings, selected) { assets, entries, md, settings, m ->
        val today = today(app.clock)
        val byAsset = entries.groupBy { it.assetId }
        val v = Valuator(app.calendar, md)
        val firstMonth = entries.minOfOrNull { YearMonth.from(it.data) } ?: YearMonth.from(today)
        val dismissed = settings.incomeDismissed.mapNotNull { k ->
            k.split('|').takeIf { it.size == 2 }?.let { (id, ym) -> runCatching { id to YearMonth.parse(ym) }.getOrNull() }
        }.toSet()
        val lastSession = md.closes.values.mapNotNull { it.latest()?.date }.filter { !it.isAfter(today) }.maxOrNull()
        YieldsState(
            v.portfolioMonth(assets, byAsset, m, today), m == YearMonth.from(today), firstMonth, lastSession,
            if (m == YearMonth.from(today)) incomeReminders(assets, byAsset, today, dismissed) else emptyList(),
            entries.isNotEmpty(),
            lastMonths(today, 12, firstMonth).map { v.portfolioMonth(assets, byAsset, it, today) },
            incomeByMonth(assets, byAsset, lastMonths(today, 12, firstMonth)),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previous() { selected.value = selected.value.minusMonths(1) }
    fun next() { if (selected.value < YearMonth.from(today(app.clock))) selected.value = selected.value.plusMonths(1) }

    fun dismiss(r: IncomeReminder) { viewModelScope.launch { app.settings.dismissIncome("${r.asset.id}|${r.month}") } }

    var completing by mutableStateOf(false)
        private set
    var completion by mutableStateOf<DailyUpdate.Completion?>(null)
        private set

    fun completeHistory() {
        if (completing) return
        completing = true
        viewModelScope.launch {
            completion = runCatching { app.completeHistory() }.getOrDefault(DailyUpdate.Completion.Failed)
            completing = false
        }
    }
}
