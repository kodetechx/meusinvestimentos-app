package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.entries.EntryType.COMPRA
import com.kodetech.investimentos.domain.entries.EntryType.VENDA
import com.kodetech.investimentos.domain.money.formatQuantity
import com.kodetech.investimentos.domain.money.parseDecimalBr
import com.kodetech.investimentos.domain.portfolio.isOpen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class P2DomainTest {
    @Test fun `INV-T-11-01 user override of the declared profile`() {
        val etf = Asset("a", AssetClass.ETF, "BOVA11", "BOVA11", profileOverride = IncomeProfile.PAGA_TODO_MES)
        assertEquals(IncomeProfile.PAGA_TODO_MES, etf.declaredProfile)
        assertTrue(etf.profileUserDefined)
        assertFalse(etf.copy(profileOverride = null).profileUserDefined)
        assertEquals(IncomeProfile.SO_PRECO, etf.copy(profileOverride = null).declaredProfile)
    }

    @Test fun `INV-T-18-01 fully sold asset is not open`() {
        val fii = Asset("a1", AssetClass.FII, "KNRI11", "KNRI11")
        val es = listOf(entry("03/11/2026", COMPRA, "1500", "10", "150"), entry("20/11/2026", VENDA, "1520", "10", "152"))
        assertFalse(isOpen(fii, es))
        assertTrue(isOpen(fii, es.take(1)))
    }

    @Test fun `pt-BR numbers parse and format`() {
        assertEquals(bd("1234.56"), parseDecimalBr("1.234,56"))
        assertEquals(bd("1500"), parseDecimalBr("1.500"))
        assertEquals(bd("0.5"), parseDecimalBr("0,5"))
        assertEquals(bd("150.5"), parseDecimalBr("150.5"))
        assertEquals(bd("10"), parseDecimalBr("R$ 10"))
        assertNull(parseDecimalBr("abc"))
        assertEquals("1.250,5", formatQuantity(bd("1250.50000000")))
    }
}
