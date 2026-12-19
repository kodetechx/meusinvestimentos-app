package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.EntryType.APLICACAO
import com.kodetech.investimentos.domain.entries.EntryType.RESGATE
import com.kodetech.investimentos.domain.portfolio.isOpen
import com.kodetech.investimentos.domain.valuation.Curve
import com.kodetech.investimentos.domain.valuation.Factor
import com.kodetech.investimentos.domain.valuation.LotEngine
import com.kodetech.investimentos.domain.valuation.titlesHeld
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** P11 (addendum v1.0.1): Tesouro Direto positions follow the number of titles (INV-BR-78). */
class P11DomainTest {
    // fictitious Tesouro Selic: 0,40 título for R$ 4.000,00
    private val buys = listOf(
        entry("01/03/2023", APLICACAO, "1000.00", "0.10", "10000.00"),
        entry("15/03/2023", APLICACAO, "3000.00", "0.30", "10000.00"),
    )

    /** A curve that values the whole position 10 % above cost whatever the dates. */
    private val curve = Curve { _, _ -> Factor(bd("1.1"), false) }

    @Test fun `INV-T-78-01 a sale of titles removes that fraction of the cost`() {
        // a quarter of the titles: a quarter of the cost leaves, whatever the curve says they are worth
        val sale = entry("01/06/2024", RESGATE, "1150.00", "0.10", "11500.00")
        val v = LotEngine(curve).valueAt(buys + sale, d("01/06/2024"))
        assertMoney("1000.00", v.state.custoBaixado)
        assertMoney("3000.00", v.state.custo)
        assertMoney("150.00", v.state.realizado)
        assertEquals(0, bd("0.30").compareTo(v.state.titulos))
    }

    @Test fun `INV-T-78-03 the last title sold closes the asset even if the curve leaves a residue`() {
        val sales = listOf(
            entry("01/06/2024", RESGATE, "1150.00", "0.10"), entry("01/09/2024", RESGATE, "1180.00", "0.10"),
            entry("01/12/2024", RESGATE, "2400.00", "0.20"),
        )
        val v = LotEngine(curve).valueAt(buys + sales, d("01/12/2024"))
        assertEquals(0, v.valor.signum())
        assertMoney("0.00", v.state.custo)
        assertMoney("730.00", v.state.realizado)
        val tesouro = Asset("a1", AssetClass.TESOURO, "Tesouro Selic 2030", "TESOUROSELIC2030", Indexador.SELIC)
        assertFalse(isOpen(tesouro, buys + sales))
    }

    @Test fun `without quantities the value rule still applies`() {
        val es = listOf(entry("04/09/2023", APLICACAO, "1000"), entry("10/06/2024", RESGATE, "500", "0.1"))
        assertEquals(null, titlesHeld(es, d("10/06/2024")))
        assertMoney("500.00", LotEngine(com.kodetech.investimentos.domain.valuation.FLAT_CURVE).valueAt(es, d("10/06/2024")).valor)
    }
}
