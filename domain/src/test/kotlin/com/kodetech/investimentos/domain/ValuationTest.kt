package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.normalizeCnpj
import com.kodetech.investimentos.domain.assets.normalizeTicker
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.EntryError
import com.kodetech.investimentos.domain.entries.EntryType.*
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.entries.checkTimeline
import com.kodetech.investimentos.domain.entries.validateEntry
import com.kodetech.investimentos.domain.money.BigMath
import com.kodetech.investimentos.domain.money.MC
import com.kodetech.investimentos.domain.money.money
import com.kodetech.investimentos.domain.valuation.*
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.*

class ValuationTest {
    private val cal = BusinessCalendar()

    @Test fun `INV-T-09-01 identifiers are normalized`() {
        assertEquals("KNRI11", normalizeTicker("knri11 "))
        assertNull(normalizeCnpj("11.111.111/1111-11"))
        assertEquals("11222333000181", normalizeCnpj("11.222.333/0001-81"))
    }

    @Test fun `INV-T-10-01 no quote falls back to purchase price`() {
        val es = listOf(entry("01/12/2026", COMPRA, "1500", "10", "150"))
        val p = VariableIncome.currentPrice(DatedSeries.EMPTY, d("16/12/2026"), es)!!
        assertTrue(p.semCotacao)
        assertMoney("1500.00", VariableIncome.valorAtual(VariableIncome.position(es), p.value))
    }

    @Test fun `INV-T-14-01 future date refused`() {
        assertEquals(EntryError.FutureDate, validateEntry(entry("17/12/2026", COMPRA, "10", "1", "10"), d("16/12/2026")))
    }

    @Test fun `INV-T-15-01 overselling refused naming available`() {
        val sale = entry("05/12/2026", VENDA, "1800", "12", "150")
        val r = checkTimeline(listOf(entry("01/12/2026", COMPRA, "1500", "10", "150"), sale), sale)
        assertEquals(EntryError.Oversold(bd("10"), d("05/12/2026")), r)
    }

    @Test fun `INV-T-15-02 deleting a purchase that a later sale needs is refused`() {
        val sale = entry("10/12/2026", VENDA, "1200", "8", "150")
        val r = checkTimeline(listOf(sale), null)
        assertIs<EntryError.BreaksLaterSale>(r)
        assertEquals(sale, r.sale)
    }

    @Test fun `INV-T-19-01 average price and realized`() {
        val p = VariableIncome.position(listOf(
            entry("01/12/2026", COMPRA, "1000", "10", "100"),
            entry("02/12/2026", COMPRA, "1200", "10", "120"),
            entry("03/12/2026", VENDA, "650", "5", "130"),
        ))
        assertMoney("110.00", p.precoMedio)
        assertMoney("100.00", p.realizado)
        assertEquals(0, bd("15").compareTo(p.qtd))
        assertMoney("1650.00", p.custo)
    }

    @Test fun `INV-T-19a-01 split keeps cost`() {
        val p = VariableIncome.position(listOf(
            entry("01/12/2026", COMPRA, "4000", "100", "40"),
            entry("02/12/2026", EVENTO, "0") { copy(subtipoEvento = EventKind.DESDOBRAMENTO, fator = bd("4")) },
        ))
        assertEquals(0, bd("400").compareTo(p.qtd))
        assertMoney("4000.00", p.custo)
        assertMoney("10.00", p.precoMedio)
    }

    @Test fun `INV-T-20-01 value and result`() {
        val buy = entry("01/12/2026", COMPRA, "1500", "10", "150")
        val p = VariableIncome.position(listOf(buy))
        val q = bd("146.47")
        assertMoney("1464.70", VariableIncome.valorAtual(p, q))
        assertMoney("150.00", p.precoMedio)
        assertMoney("-35.30", VariableIncome.resultado(p, q))
        val p2 = VariableIncome.position(listOf(buy, entry("15/12/2026", PROVENTO, "11")))
        assertMoney("-24.30", VariableIncome.resultado(p2, q))
    }

    @Test fun `INV-T-22-01 session change in reais`() {
        assertMoney("-17.79", VariableIncome.sessionChangeValue(bd("1464.70"), bd("-1.20")))
    }

    @Test fun `INV-T-22-02 session change percent`() {
        assertMoney("-1.20", VariableIncome.sessionChangePct(bd("146.47"), bd("148.25")))
    }

    @Test fun `INV-T-23-01 proportional withdrawal across lots`() {
        // synthetic curve: lot of 01/11 → +10%, lot of 01/12 → +100/3000
        val curve = Curve { from, _ ->
            Factor(if (from == d("01/11/2026")) bd("1.1") else bd("3100").divide(bd("3000"), MC), false)
        }
        val engine = LotEngine(curve)
        val es = listOf(entry("01/11/2026", APLICACAO, "1000"), entry("01/12/2026", APLICACAO, "3000"))
        val before = engine.valueAt(es, d("10/12/2026"))
        assertMoney("4200.00", before.valor)
        val after = engine.valueAt(es + entry("10/12/2026", RESGATE, "2100"), d("10/12/2026"))
        assertEquals(listOf("550.00", "1550.00").map(::bd), after.state.lots.map { (it.base * curve.factor(it.start, d("10/12/2026"))!!.value).money() })
        assertMoney("2000.00", after.state.custo)
        assertMoney("100.00", after.state.realizado)
    }

    @Test fun `INV-T-24-01 balance adjustment replaces the estimate`() {
        val curve = PrefixadoCurve(cal, bd("0.10"))
        val engine = LotEngine(curve)
        val es = listOf(entry("01/06/2026", APLICACAO, "1000"), entry("10/12/2026", AJUSTE_SALDO, "1047.30"))
        val v = engine.valueAt(es, d("10/12/2026"))
        assertMoney("1047.30", v.valor)
        assertMoney("1000.00", v.state.custo)
        assertEquals(d("10/12/2026"), v.state.ajustadoEm)
        val later = engine.valueAt(es, d("11/12/2026"))
        assertMoney((bd("1047.30") * curve.factor(d("10/12/2026"), d("11/12/2026")).value).money().toPlainString(), later.valor)
    }

    private fun syntheticCdi(days: Int, annual: String, from: LocalDate): Pair<DatedSeries, LocalDate> {
        val dailyPct = (BigMath.pow(bd(annual), BigDecimal.ONE.divide(bd("252"), MC)) - BigDecimal.ONE).multiply(bd("100"))
        val map = linkedMapOf<LocalDate, BigDecimal>()
        var x = from
        while (map.size < days) { if (cal.isBusinessDay(x)) map[x] = dailyPct; x = x.plusDays(1) }
        return DatedSeries(map) to x
    }

    @Test fun `INV-T-25-01 CDI 100 and 110 percent over 252 business days`() {
        val start = d("04/01/2027")
        val (series, end) = syntheticCdi(252, "1.1365", start)
        val es = listOf(entry("04/01/2027", APLICACAO, "1000"))
        assertMoney("1136.50", LotEngine(PosFixadoCurve(cal, series)).valueAt(es, end).valor)
        assertMoney("1151.13", LotEngine(PosFixadoCurve(cal, series, bd("1.10"))).valueAt(es, end).valor)
    }

    @Test fun `INV-T-25-02 unpublished rate uses the last one and is estimado`() {
        val (series, end) = syntheticCdi(10, "1.1365", d("04/01/2027"))
        val v = LotEngine(PosFixadoCurve(cal, series)).valueAt(listOf(entry("04/01/2027", APLICACAO, "1000")), end.plusDays(3))
        assertTrue(v.estimado)
        val exact = LotEngine(PosFixadoCurve(cal, series)).valueAt(listOf(entry("04/01/2027", APLICACAO, "1000")), end)
        assertFalse(exact.estimado)
    }

    @Test fun `INV-T-26-01 prefixado 126 business days`() {
        val curve = PrefixadoCurve(cal, bd("0.125"))
        val from = d("04/01/2027")
        var to = from
        while (cal.businessDaysBetween(from, to) < 126) to = to.plusDays(1)
        assertMoney("1060.66", bd("1000") * curve.factor(from, to).value)
    }

    @Test fun `INV-T-27-01 IPCA plus over two full months`() {
        // Sep + Oct 2026 = 21 + 21 = 42 business days
        val ipca = DatedSeries(mapOf(d("01/09/2026") to bd("0.40"), d("01/10/2026") to bd("0.50")))
        assertEquals(42, cal.businessDaysBetween(d("31/08/2026"), d("31/10/2026")))
        val f = IpcaMaisCurve(cal, ipca, bd("0.065")).factor(d("31/08/2026"), d("31/10/2026"))!!
        assertMoney("1019.67", bd("1000") * f.value)
        assertFalse(f.estimado)
    }

    @Test fun `INV-T-31-01 savings earns only on the anniversary`() {
        val engine = LotEngine(PoupancaCurve(DatedSeries(mapOf(d("10/12/2026") to bd("0.6000")))), WithdrawalOrder.NEWEST_FIRST)
        val es = listOf(entry("10/11/2026", APLICACAO, "1000"))
        assertMoney("1000.00", engine.valueAt(es, d("09/12/2026")).valor)
        assertMoney("1006.00", engine.valueAt(es, d("10/12/2026")).valor)
    }

    @Test fun `INV-T-31-02 deposit on the 30th has anniversary on day 1`() {
        val series = DatedSeries(mapOf(d("01/03/2027") to bd("1.0")))
        val c = PoupancaCurve(series)
        assertEquals(0, BigDecimal.ONE.compareTo(c.factor(d("30/01/2027"), d("28/02/2027"))!!.value))
        assertEquals(0, bd("1.01").compareTo(c.factor(d("30/01/2027"), d("01/03/2027"))!!.value))
    }

    @Test fun `INV-T-32-01 fund quotas`() {
        val quotas = DatedSeries(mapOf(d("01/12/2026") to bd("2.50000000"), d("15/12/2026") to bd("2.53125000")))
        val v = FundValuationRule.valueAt(listOf(entry("01/12/2026", APLICACAO, "5000")), quotas, d("16/12/2026"))
        assertEquals(0, bd("2000").compareTo(v.cotas))
        assertMoney("5062.50", v.valor)
    }
}
