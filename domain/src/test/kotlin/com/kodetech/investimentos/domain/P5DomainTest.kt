package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Cupom
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.incomeReminders
import com.kodetech.investimentos.domain.portfolio.monthYield
import com.kodetech.investimentos.domain.portfolio.portfolioMonth
import com.kodetech.investimentos.domain.valuation.DatedSeries
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class P5DomainTest {
    private val cal = BusinessCalendar()
    private val knri = Asset("knri", AssetClass.FII, "Kinea Renda", "KNRI11")

    @Test fun `INV-T-34-01 months without price history are parcial`() {
        // bought 5 months of yields ago (August), closes only from the end of September (3 months of history)
        val petr = Asset("petr", AssetClass.ACOES, "Petrobras", "PETR4")
        val es = listOf(entry("03/08/2026", EntryType.COMPRA, "3000", "100", "30") { copy(assetId = "petr") })
        val closes = DatedSeries(listOf("30/09/2026", "30/10/2026", "30/11/2026", "16/12/2026").associate { d(it) to bd("35") })
        val v = Valuator(cal, MarketData(closes = mapOf("PETR4" to closes)))
        val today = d("16/12/2026")
        val parcial = (8..12).associate { m -> m to v.monthYield(petr, es, YearMonth.of(2026, m), today).parcial }
        assertEquals(mapOf(8 to true, 9 to true, 10 to false, 11 to false, 12 to false), parcial)
    }

    @Test fun `INV-T-35-03 through the portfolio month - poupanca`() {
        val poup = Asset("poup", AssetClass.POUPANCA, "Poupança", "POUP")
        val es = mapOf("poup" to listOf(entry("10/11/2026", EntryType.APLICACAO, "1000") { copy(assetId = "poup") }))
        val v = Valuator(cal, MarketData(poupanca = DatedSeries(mapOf(d("10/12/2026") to bd("0.6000")))))
        val dec = v.portfolioMonth(listOf(poup), es, YearMonth.of(2026, 12), d("16/12/2026"))
        assertMoney("6.00", dec.rendimento)
        assertMoney("0.60", dec.pct!!)
        assertMoney("6.00", dec.valorizacao)
        val nov = v.portfolioMonth(listOf(poup), es, YearMonth.of(2026, 11), d("16/12/2026"))
        assertMoney("0.00", nov.rendimento)
    }

    private val knriEntries = mapOf(
        "knri" to listOf(
            entry("03/09/2026", EntryType.COMPRA, "1500", "10", "150") { copy(assetId = "knri") },
            entry("13/11/2026", EntryType.PROVENTO, "11") { copy(assetId = "knri") },
        ),
    )

    @Test fun `INV-T-38-01 monthly payer reminder from the 20th with the last amount per share`() {
        val a = knri.copy(profileOverride = null) // FII default profile is PAGA_TODO_MES
        assertTrue(incomeReminders(listOf(a), knriEntries, d("19/12/2026"), emptySet()).isEmpty())
        val r = incomeReminders(listOf(a), knriEntries, d("20/12/2026"), emptySet()).single()
        assertMoney("11.00", r.suggested!!)
        // gone after a December income entry
        val paid = knriEntries.mapValues { (_, l) -> l + entry("20/12/2026", EntryType.PROVENTO, "11.20") { copy(assetId = "knri") } }
        assertTrue(incomeReminders(listOf(a), paid, d("20/12/2026"), emptySet()).isEmpty())
        // gone after "Não pagou este mês"
        assertTrue(incomeReminders(listOf(a), knriEntries, d("20/12/2026"), setOf("knri" to YearMonth.of(2026, 12))).isEmpty())
    }

    @Test fun `INV-BR-38 suggestion follows the current quantity`() {
        val more = knriEntries.mapValues { (_, l) -> l + entry("01/12/2026", EntryType.COMPRA, "740", "5", "148") { copy(assetId = "knri") } }
        assertMoney("16.50", incomeReminders(listOf(knri), more, d("21/12/2026"), emptySet()).single().suggested!!)
    }

    @Test fun `INV-BR-28 coupon month reminder for semiannual fixed income`() {
        val deb = Asset("deb", AssetClass.DEBENTURES_CRI_CRA, "Debênture X", "DEBX", Indexador.IPCA, bd("6.5"), d("15/06/2030"), cupom = Cupom.SEMIANNUAL)
        val es = mapOf("deb" to listOf(entry("15/06/2026", EntryType.APLICACAO, "1000") { copy(assetId = "deb") }))
        assertTrue(incomeReminders(listOf(deb), es, d("14/12/2026"), emptySet()).isEmpty())
        val r = incomeReminders(listOf(deb), es, d("15/12/2026"), emptySet()).single()
        assertTrue(r.coupon)
        assertNull(r.suggested)
        assertTrue(incomeReminders(listOf(deb), es, d("15/11/2026"), emptySet()).isEmpty())
    }
}
