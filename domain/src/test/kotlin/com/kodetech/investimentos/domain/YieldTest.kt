package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType.*
import com.kodetech.investimentos.domain.entries.upTo
import com.kodetech.investimentos.domain.valuation.*
import com.kodetech.investimentos.domain.yield.monthlyYield
import com.kodetech.investimentos.domain.yield.observeIncome
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import kotlin.test.*

class YieldTest {
    private val closes = DatedSeries(mapOf(d("30/11/2026") to bd("150.00"), d("31/12/2026") to bd("146.47")))

    private fun marketValueAt(es: List<Entry>, closes: DatedSeries) = { day: LocalDate ->
        val sub = es.upTo(day)
        val p = VariableIncome.position(sub)
        val price = VariableIncome.currentPrice(closes, day, sub)?.value ?: BigDecimal.ZERO
        VariableIncome.valorAtual(p, price)
    }

    @Test fun `INV-T-35-01 monthly yield with income and no trades`() {
        val es = listOf(entry("03/11/2026", COMPRA, "1500", "10", "150"), entry("15/12/2026", PROVENTO, "11"))
        val y = monthlyYield(es, YearMonth.of(2026, 12), d("31/12/2026"), marketValueAt(es, closes))
        assertMoney("-24.30", y.rendimento)
        assertMoney("-1.62", y.pct!!)
        assertMoney("-35.30", y.valorizacao)
        assertMoney("11.00", y.proventos)
    }

    @Test fun `INV-T-35-02 monthly yield with a purchase`() {
        val es = listOf(
            entry("03/11/2026", COMPRA, "1500", "10", "150"),
            entry("10/12/2026", COMPRA, "740", "5", "148"),
            entry("15/12/2026", PROVENTO, "11"),
        )
        val y = monthlyYield(es, YearMonth.of(2026, 12), d("31/12/2026"), marketValueAt(es, closes))
        assertMoney("2197.05", y.vFim)
        assertMoney("-31.95", y.rendimento)
        assertMoney("2240.00", y.base)
        assertMoney("-1.43", y.pct!!)
    }

    @Test fun `INV-T-35-03 savings monthly yield`() {
        val engine = LotEngine(PoupancaCurve(DatedSeries(mapOf(d("10/12/2026") to bd("0.6000")))), WithdrawalOrder.NEWEST_FIRST)
        val es = listOf(entry("10/11/2026", APLICACAO, "1000"))
        val v = { day: LocalDate -> engine.valueAt(es, day).valor }
        assertMoney("0.00", monthlyYield(es, YearMonth.of(2026, 11), d("31/12/2026"), v).rendimento)
        assertMoney("6.00", monthlyYield(es, YearMonth.of(2026, 12), d("31/12/2026"), v).rendimento)
    }

    @Test fun `INV-T-37-01 observed income profile`() {
        val es = listOf("15/06/2026", "15/07/2026", "15/08/2026", "15/10/2026", "15/11/2026")
            .map { entry(it, PROVENTO, "5") }
        val o = observeIncome(es, d("16/12/2026"))
        assertEquals(5, o.monthsWithIncome)
        assertEquals(IncomeProfile.PAGA_TODO_MES, o.profile)
    }

    @Test fun `INV-BR-37 only held months count - a new holding is not observed yet`() {
        val es = listOf(entry("03/11/2026", COMPRA, "1500", "10", "150"), entry("13/11/2026", PROVENTO, "11"))
        assertEquals(null, observeIncome(es, d("16/12/2026")).profile)
        // held Sep–Nov, paid in Sep and Nov → 2 of 3 is not "every month"
        val three = listOf(entry("01/09/2026", COMPRA, "1500", "10", "150"), entry("13/09/2026", PROVENTO, "11"), entry("13/11/2026", PROVENTO, "11"))
        assertEquals(IncomeProfile.PAGA_AS_VEZES, observeIncome(three, d("16/12/2026")).profile)
    }

    @Test fun `P1 property a - monthly yields add up to the whole period`() {
        val rnd = Random(42)
        val days = (0 until 180).map { d("01/07/2026").plusDays(it.toLong()) }
        val prices = DatedSeries(days.associateWith { BigDecimal(100 + rnd.nextInt(-20, 21)).setScale(2) })
        repeat(20) {
            var held = 0
            val es = days.filter { rnd.nextInt(10) == 0 }.mapNotNull { day ->
                val px = prices.at(day)!!.value
                when (rnd.nextInt(3)) {
                    0 -> { val q = rnd.nextInt(1, 10); held += q; entry(fmt(day), COMPRA, (px * BigDecimal(q)).toPlainString(), "$q", px.toPlainString()) }
                    1 -> if (held > 0) { val q = rnd.nextInt(1, held + 1); held -= q; entry(fmt(day), VENDA, (px * BigDecimal(q)).toPlainString(), "$q", px.toPlainString()) } else null
                    else -> entry(fmt(day), PROVENTO, "${rnd.nextInt(1, 50)}")
                }
            }
            val v = marketValueAt(es, prices)
            val today = d("31/12/2026")
            val months = (7..12).map { YearMonth.of(2026, it) }
            val ys = months.map { monthlyYield(es, it, today, v) }
            val total = ys.reduce { a, b -> a + b }
            val whole = v(today) - v(d("30/06/2026")) - total.aportes + total.retiradas + total.proventos
            assertEquals(0, whole.compareTo(ys.fold(BigDecimal.ZERO) { a, y -> a + y.rendimento }))
        }
    }

    @Test fun `P1 property b - order of entries on different days does not change a curve asset`() {
        val engine = LotEngine(PrefixadoCurve(com.kodetech.investimentos.domain.calendar.BusinessCalendar(), bd("0.12")))
        val es = listOf(entry("01/03/2026", APLICACAO, "1000"), entry("01/05/2026", APLICACAO, "500"), entry("01/08/2026", RESGATE, "300"))
        val a = engine.valueAt(es, d("16/12/2026")).valor
        val b = engine.valueAt(es.reversed(), d("16/12/2026")).valor
        assertEquals(0, a.compareTo(b))
    }

    private fun fmt(x: LocalDate) = "%02d/%02d/%04d".format(x.dayOfMonth, x.monthValue, x.year)
}
