package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.EvolutionRange
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.evolution
import com.kodetech.investimentos.domain.portfolio.incomeByMonth
import com.kodetech.investimentos.domain.portfolio.lastMonths
import com.kodetech.investimentos.domain.portfolio.sampleDates
import com.kodetech.investimentos.domain.valuation.DatedSeries
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class P6DomainTest {
    @Test fun `sample dates include both ends and stay within the limit`() {
        val s = sampleDates(d("16/12/2025"), d("16/12/2026"), 60)
        assertEquals(d("16/12/2025"), s.first())
        assertEquals(d("16/12/2026"), s.last())
        assertTrue(s.size <= 60)
        assertEquals(listOf(d("16/12/2026")), sampleDates(d("16/12/2026"), d("16/12/2026")))
    }

    @Test fun `evolution - patrimonio and investido at each sampled day`() {
        val knri = Asset("k", AssetClass.FII, "KNRI11", "KNRI11")
        val es = mapOf("k" to listOf(
            entry("03/11/2026", EntryType.COMPRA, "1500", "10", "150") { copy(assetId = "k") },
            entry("01/12/2026", EntryType.COMPRA, "740", "5", "148") { copy(assetId = "k") },
        ))
        val md = MarketData(closes = mapOf("KNRI11" to DatedSeries(mapOf(d("30/11/2026") to bd("154"), d("16/12/2026") to bd("147.39")))))
        val pts = Valuator(BusinessCalendar(), md).evolution(listOf(knri), es, EvolutionRange.TUDO, d("16/12/2026"))
        assertEquals(d("03/11/2026"), pts.first().date)
        assertMoney("1500.00", pts.first().patrimonio) // no close yet → last entry price
        assertMoney("1500.00", pts.first().investido)
        assertMoney("2210.85", pts.last().patrimonio) // 15 × 147,39
        assertMoney("2240.00", pts.last().investido)
    }

    @Test fun `income by month - top assets and Outros`() {
        val assets = (1..9).map { Asset("a$it", AssetClass.FII, "F$it", "F${it}11") }
        val es = assets.associate { a ->
            a.id to listOf(entry("10/11/2026", EntryType.PROVENTO, a.id.drop(1)) { copy(assetId = a.id) })
        }
        val months = lastMonths(d("16/12/2026"), 2)
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12)), months)
        val r = incomeByMonth(assets, es, months)
        val nov = r.first()
        assertEquals(listOf("a9", "a8", "a7", "a6", "a5", "a4", "a3"), nov.byAsset.map { it.first.id })
        assertMoney("3.00", nov.outros) // a1 + a2
        assertMoney("45.00", nov.total)
        assertMoney("0.00", r.last().total)
    }

    @Test fun `INV-BR-21 portfolio result percent counts the cost of what was sold`() {
        val stock = Asset("s", AssetClass.ACOES, "PETR4", "PETR4")
        val cdb = Asset("c", AssetClass.CDB_LC, "CDB", "CDB1", com.kodetech.investimentos.domain.assets.Indexador.PRE, bd("0"))
        val byAsset = mapOf(
            "s" to listOf(entry("02/12/2026", EntryType.COMPRA, "10000", "10", "1000") { copy(assetId = "s") },
                entry("09/12/2026", EntryType.VENDA, "12000", "10", "1200") { copy(assetId = "s") }),
            "c" to listOf(entry("10/12/2026", EntryType.APLICACAO, "1000") { copy(assetId = "c") }),
        )
        val today = d("16/12/2026")
        val v = Valuator(BusinessCalendar(), MarketData())
        val vals = listOf(stock, cdb).map { v.value(it, byAsset.getValue(it.id), today) }
        val s = com.kodetech.investimentos.domain.portfolio.summarize(vals, byAsset, v, today)
        assertMoney("1000.00", s.investido)
        assertMoney("2000.00", s.resultado)
        // 2.000 ÷ (1.000 held + 10.000 written off by the sale), not 2.000 ÷ 1.000 = 200%
        assertMoney("18.18", s.resultadoPct!!)
    }
}
