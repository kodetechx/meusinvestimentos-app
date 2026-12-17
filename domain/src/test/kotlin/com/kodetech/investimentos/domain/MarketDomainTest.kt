package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.calendar.BRASILIA
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.portfolio.MarketSchedule
import com.kodetech.investimentos.domain.portfolio.annualFromDaily
import com.kodetech.investimentos.domain.portfolio.b3QuoteTicker
import com.kodetech.investimentos.domain.portfolio.ipca12m
import com.kodetech.investimentos.domain.portfolio.isStale
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarketDomainTest {
    private val cal = BusinessCalendar()

    @Test fun `INV-T-43-01 a price four sessions old is stale`() {
        // last session on 16/12/2026 (Wed); 10/12 (Thu) is 4 sessions before (11, 14, 15, 16)
        assertTrue(isStale(d("10/12/2026"), d("16/12/2026"), cal))
        assertFalse(isStale(d("11/12/2026"), d("16/12/2026"), cal))
        // weekend shows the last session normally
        assertFalse(isStale(d("11/12/2026"), d("13/12/2026"), cal))
    }

    @Test fun `reference date flips at the daily run time`() {
        assertEquals(d("16/12/2026"), MarketSchedule.referenceDate(ZonedDateTime.of(2026, 12, 16, 21, 30, 0, 0, BRASILIA)))
        assertEquals(d("15/12/2026"), MarketSchedule.referenceDate(ZonedDateTime.of(2026, 12, 16, 21, 29, 0, 0, BRASILIA)))
        assertEquals(d("16/12/2026"), MarketSchedule.referenceDate(ZonedDateTime.of(2026, 12, 17, 7, 0, 0, 0, BRASILIA)))
    }

    @Test fun `next run slot`() {
        fun t(day: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, BRASILIA)
        assertEquals(t(16, 21, 30), MarketSchedule.nextRun(t(16, 10, 0)))
        assertEquals(t(16, 23, 30), MarketSchedule.nextRun(t(16, 21, 30)))
        assertEquals(t(17, 7, 0), MarketSchedule.nextRun(t(16, 23, 45)))
        assertEquals(t(16, 7, 0), MarketSchedule.nextRun(t(16, 3, 0)))
    }

    @Test fun `fractional ticker maps to base`() {
        assertEquals("PETR4", b3QuoteTicker("PETR4F"))
        assertEquals("KNRI11", b3QuoteTicker("KNRI11F"))
        assertEquals("BOVA11", b3QuoteTicker("BOVA11"))
    }

    @Test fun `indicators for the Cotacoes tab`() {
        // 0,050788% a.d. (SGS 12 on 01/12/2026) → 13,65% a.a.
        assertMoney("13.65", annualFromDaily(bd("0.050788")))
        assertNull(ipca12m(List(11) { bd("0.4") }))
        assertMoney("4.91", ipca12m(List(12) { bd("0.4") })!!)
    }
}
