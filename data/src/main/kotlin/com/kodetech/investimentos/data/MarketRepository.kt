package com.kodetech.investimentos.data

import com.kodetech.investimentos.data.db.FundQuotaEntity
import com.kodetech.investimentos.data.db.IndicatorHistoryEntity
import com.kodetech.investimentos.data.db.PriceHistoryEntity
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.market.Indicator
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.valuation.DatedSeries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The cached market history as the domain's [MarketData] (INV-BR-34). */
class MarketRepository(db: AppDatabase) {
    private val dao = db.market()

    val marketData: Flow<MarketData> = combine(dao.observePrices(), dao.observeIndicators(), dao.observeQuotas(), ::marketData)

    /** The same data read once (safe inside a transaction, where an observed flow is not). */
    suspend fun current(): MarketData = marketData(dao.allPrices(), dao.allIndicators(), dao.allQuotas())

    private fun marketData(prices: List<PriceHistoryEntity>, indicators: List<IndicatorHistoryEntity>, quotas: List<FundQuotaEntity>): MarketData {
        val ind = indicators.groupBy { it.code }.mapValues { (_, l) -> DatedSeries(l.associate { it.refDate to it.value }) }
        return MarketData(
            closes = prices.groupBy { it.symbol }.mapValues { (_, l) -> DatedSeries(l.associate { it.date to it.close }) },
            cdi = ind[Indicator.CDI_D.code] ?: MarketData.EMPTY,
            selic = ind[Indicator.SELIC_D.code] ?: MarketData.EMPTY,
            ipca = ind[Indicator.IPCA_M.code] ?: MarketData.EMPTY,
            poupanca = ind[Indicator.POUP_195.code] ?: MarketData.EMPTY,
            quotas = quotas.groupBy { it.cnpj }.mapValues { (_, l) -> DatedSeries(l.associate { it.date to it.quota }) },
        )
    }
}
