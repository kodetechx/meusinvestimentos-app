package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.isOpen
import com.kodetech.investimentos.domain.portfolio.summarize
import com.kodetech.investimentos.domain.valuation.DatedSeries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class P4DomainTest {
    private val cal = BusinessCalendar()
    private val today = d("16/12/2026")

    private val petr = Asset("petr", AssetClass.ACOES, "Petrobras PN", "PETR4")
    private val knri = Asset("knri", AssetClass.FII, "Kinea Renda", "KNRI11")
    private val pre = Asset("pre", AssetClass.CDB_LC, "CDB Pré", "CDBPRE", Indexador.PRE, bd("12.5"), d("02/01/2029"))
    private val poup = Asset("poup", AssetClass.POUPANCA, "Poupança", "POUP")
    private val closed = Asset("old", AssetClass.CDB_LC, "CDB antigo", "CDBOLD", Indexador.CDI, bd("100"), d("02/01/2029"))

    private fun e(a: Asset, data: String, tipo: EntryType, valor: String, qtd: String? = null, preco: String? = null): Entry =
        entry(data, tipo, valor, qtd, preco) { copy(assetId = a.id) }

    private val entries = listOf(
        e(petr, "01/10/2026", EntryType.COMPRA, "3000", "100", "30"),
        e(knri, "03/11/2026", EntryType.COMPRA, "1500", "10", "150"),
        e(knri, "14/12/2026", EntryType.PROVENTO, "11"),
        e(pre, "01/12/2026", EntryType.APLICACAO, "1000"),
        e(poup, "10/11/2026", EntryType.APLICACAO, "1000"),
        e(closed, "01/10/2026", EntryType.APLICACAO, "500"),
        e(closed, "05/10/2026", EntryType.RESGATE, "500"),
    ).groupBy { it.assetId }

    private val md = MarketData(
        closes = mapOf(
            "PETR4" to DatedSeries(mapOf(d("15/12/2026") to bd("39.04"), d("16/12/2026") to bd("38.91"))),
            "KNRI11" to DatedSeries(mapOf(d("16/12/2026") to bd("146.47"))),
        ),
        poupanca = DatedSeries(mapOf(d("10/12/2026") to bd("0.6000"))),
    )
    private val valuator = Valuator(cal, md)
    private val assets = listOf(petr, knri, pre, poup, closed)
    private fun valuations() = assets.map { valuator.value(it, entries[it.id].orEmpty(), today) }

    @Test fun `INV-T-P4-01 every indicator equals an independent calculation`() {
        val vs = valuations().associateBy { it.asset.id }
        assertMoney("3891.00", vs.getValue("petr").valor)
        assertMoney("-13.00", vs.getValue("petr").session!!.value) // 100 × (38,91 − 39,04)
        assertMoney("1464.70", vs.getValue("knri").valor)
        assertMoney("-24.30", vs.getValue("knri").resultado)
        assertMoney("1005.15", vs.getValue("pre").valor) // 1000 × 1,125^(11/252)
        assertMoney("1006.00", vs.getValue("poup").valor)
        assertFalse(vs.getValue("old").open)

        val s = summarize(vs.values.toList(), entries, valuator, today)
        assertMoney("7366.85", s.patrimonio)
        assertMoney("6500.00", s.investido)
        assertMoney("877.85", s.resultado)
        assertMoney("877.85", s.rendeuNoMes) // every asset's whole result fell in December or before with fallback prices
        assertMoney("11.00", s.proventosMes)
        assertMoney("11.00", s.proventos12m)
        assertMoney("-13.00", s.bolsaValor!!)
        assertEquals(bd("-0.24"), s.bolsaPct!!.setScale(2, java.math.RoundingMode.HALF_EVEN))
        assertEquals(d("16/12/2026"), s.bolsaData)
        assertEquals(AssetClass.ACOES, s.alocacao.first().first)
        assertMoney("100.00", s.alocacao.fold(bd("0")) { a, p -> a + p.second })
        assertFalse(s.bolsaNegativa)
    }

    @Test fun `INV-T-45-01 the bolsa reminder follows the variable-income result`() {
        val only = mapOf("knri" to entries.getValue("knri").filter { it.tipo == EntryType.COMPRA })
        val neg = summarize(listOf(valuator.value(knri, only.getValue("knri"), today)), only, valuator, today)
        assertMoney("-35.30", neg.resultado)
        assertTrue(neg.bolsaNegativa)
        val pos = summarize(listOf(valuator.value(petr, entries.getValue("petr"), today)), entries, valuator, today)
        assertFalse(pos.bolsaNegativa)
    }

    @Test fun `price moves - month and since purchase`() {
        val v = valuator.value(petr, entries.getValue("petr"), today)
        assertNull(valuator.monthMove(petr, today)) // no close stored for November
        val since = valuator.sincePurchase(v)!!
        assertMoney("8.91", since.value)
        assertMoney("29.70", since.pct)
    }

    @Test fun `INV-BR-18 zeroed assets leave the list without market data`() {
        assertFalse(isOpen(closed, entries.getValue("old")))
        assertTrue(isOpen(pre, entries.getValue("pre")))
        assertTrue(isOpen(poup, entries.getValue("poup")))
    }

    @Test fun `CDI routing uses percent of the index and marks missing days estimado`() {
        val cdb = Asset("c", AssetClass.CDB_LC, "CDB", "C", Indexador.CDI, bd("110"), d("02/01/2029"))
        val es = listOf(e(cdb, "14/12/2026", EntryType.APLICACAO, "1000"))
        // only 14/12 published; 15/12 uses it again → estimado
        val v = Valuator(cal, MarketData(cdi = DatedSeries(mapOf(d("14/12/2026") to bd("0.050788"))))).value(cdb, es, today)
        assertTrue(v.estimado)
        // 1000 × (1 + 0,00050788 × 1,1)^2
        assertMoney("1001.12", v.valor)
    }
}
