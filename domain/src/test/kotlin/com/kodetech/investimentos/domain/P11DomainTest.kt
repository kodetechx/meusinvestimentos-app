package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.EntryType.APLICACAO
import com.kodetech.investimentos.domain.entries.EntryType.RESGATE
import com.kodetech.investimentos.domain.money.MC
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
    // Tesouro Selic 2029 of the owner's extract: 0,71 título for R$ 9.740,09 (§21.3)
    private val buys = listOf(
        entry("04/09/2023", APLICACAO, "1091.08", "0.08", "13638.44"),
        entry("21/09/2023", APLICACAO, "8092.00", "0.59", "13715.26"),
        entry("08/11/2023", APLICACAO, "557.01", "0.04", "13925.17"),
    )

    /** A curve that values the whole position at R$ 9.900,00 whatever the dates. */
    private val curve = Curve { _, _ -> Factor(bd("9900").divide(bd("9740.09"), MC), false) }

    @Test fun `INV-T-78-01 a sale of titles removes that fraction of the cost`() {
        val sale = entry("10/06/2024", RESGATE, "889.11", "0.06", "14818.52")
        val v = LotEngine(curve).valueAt(buys + sale, d("10/06/2024"))
        assertMoney("823.11", v.state.custoBaixado)
        assertMoney("8916.98", v.state.custo)
        assertMoney("66.00", v.state.realizado)
        assertEquals(0, bd("0.65").compareTo(v.state.titulos))
    }

    @Test fun `INV-T-78-03 the last title sold closes the asset even if the curve leaves a residue`() {
        val sales = listOf(
            entry("10/06/2024", RESGATE, "889.11", "0.06"), entry("30/07/2025", RESGATE, "849.05", "0.05"),
            entry("20/08/2025", RESGATE, "1883.70", "0.11"), entry("27/10/2025", RESGATE, "1935.25", "0.11"),
            entry("18/12/2025", RESGATE, "6824.91", "0.38"),
        )
        val v = LotEngine(curve).valueAt(buys + sales, d("18/12/2025"))
        assertEquals(0, v.valor.signum())
        assertMoney("0.00", v.state.custo)
        assertMoney("2641.93", v.state.realizado)
        val tesouro = Asset("a1", AssetClass.TESOURO, "Tesouro Selic 2029", "TESOUROSELIC2029", Indexador.SELIC)
        assertFalse(isOpen(tesouro, buys + sales))
    }

    @Test fun `without quantities the value rule still applies`() {
        val es = listOf(entry("04/09/2023", APLICACAO, "1000"), entry("10/06/2024", RESGATE, "500", "0.1"))
        assertEquals(null, titlesHeld(es, d("10/06/2024")))
        assertMoney("500.00", LotEngine(com.kodetech.investimentos.domain.valuation.FLAT_CURVE).valueAt(es, d("10/06/2024")).valor)
    }
}
