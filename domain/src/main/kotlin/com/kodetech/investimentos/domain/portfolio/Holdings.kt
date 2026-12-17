package com.kodetech.investimentos.domain.portfolio

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry

private val NO_MARKET = Valuator(BusinessCalendar(), MarketData())

/**
 * INV-BR-18: an asset leaves the Ativos list when it is zeroed: no units left (market, funds) or no value left
 * after the last withdrawal (curve, savings, manual). Decided without market data, so it never depends on a fetch.
 */
fun isOpen(asset: Asset, entries: List<Entry>): Boolean =
    entries.isNotEmpty() && NO_MARKET.value(asset, entries, entries.maxOf { it.data }).open
