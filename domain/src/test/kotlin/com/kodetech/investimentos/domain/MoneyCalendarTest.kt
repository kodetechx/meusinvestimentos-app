package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.money.BigMath
import com.kodetech.investimentos.domain.money.formatBrl
import com.kodetech.investimentos.domain.money.formatBrlCompact
import com.kodetech.investimentos.domain.money.formatBrlSigned
import com.kodetech.investimentos.domain.money.formatPctSigned
import java.io.File
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoneyCalendarTest {
    private val cal = BusinessCalendar()

    @Test fun `compact amounts for chart axes`() {
        mapOf(
            "1234567.89" to "R$ 1,2 mi", "2000000" to "R$ 2 mi", "136257.82" to "R$ 136 mil", "8540" to "R$ 8,5 mil",
            "10000" to "R$ 10 mil", "540.40" to "R$ 540", "10.26" to "R$ 10,26", "0" to "R$ 0,00", "-8500" to "\u2212 R$ 8,5 mil",
        ).forEach { (v, want) -> kotlin.test.assertEquals(want, formatBrlCompact(BigDecimal(v)), v) }
    }

    @Test fun `INV-T-01-01 centavos sum and format, no Double or Float in money code`() {
        assertEquals("R$ 0,30", formatBrl(bd("0.10") + bd("0.20")))
        assertEquals("R$ 2.184,60", formatBrl(bd("2184.6")))
        assertEquals("+ R$ 182,40", formatBrlSigned(bd("182.4")))
        assertEquals("− R$ 35,30", formatBrlSigned(bd("-35.3")))
        assertEquals("+ 0,92%", formatPctSigned(bd("0.92")))
        val dirs = listOf("money", "valuation", "yield", "portfolio")
            .map { File("src/main/kotlin/com/kodetech/investimentos/domain/$it") }
        val offenders = dirs.flatMap { it.walk().filter(File::isFile).toList() }
            .filter { Regex("\\b(Double|Float)\\b|toDouble\\(|toFloat\\(").containsMatchIn(it.readText()) }
        assertTrue(offenders.isEmpty(), "Double/Float in money code: $offenders")
    }

    @Test fun `INV-T-02-01 today is the Brasilia day regardless of phone zone`() {
        val clock = Clock.fixed(Instant.parse("2026-12-16T01:30:00Z"), ZoneId.of("Europe/Lisbon"))
        assertEquals(d("15/12/2026"), today(clock))
    }

    @Test fun `INV-T-07-01 holidays of 2027 and 251 business days`() {
        val h = cal.holidays(2027)
        listOf("08/02/2027", "09/02/2027", "26/03/2027", "27/05/2027").forEach { assertTrue(d(it) in h, it) }
        assertEquals(251, cal.businessDaysBetween(d("31/12/2026"), d("31/12/2027")))
    }

    @Test fun `INV-T-07-02 twenty business days over the year turn`() {
        assertEquals(20, cal.businessDaysBetween(d("16/12/2026"), d("15/01/2027")))
    }

    @Test fun `INV-T-08-01 24 December is a business day but not a B3 session`() {
        assertTrue(cal.isBusinessDay(d("24/12/2026")))
        assertFalse(cal.isB3Session(d("24/12/2026")))
    }

    @Test fun `BigMath pow matches known roots`() {
        assertEquals(bd("1.06066017177982128660126654316"), BigMath.pow(bd("1.125"), bd("0.5")).round(java.math.MathContext(30)))
        assertEquals(BigDecimal.ONE.compareTo(BigMath.pow(bd("1.1365"), bd("0"))), 0)
    }
}
