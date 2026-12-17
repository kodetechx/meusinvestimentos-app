package com.kodetech.investimentos

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.portfolio.AssetValuation
import com.kodetech.investimentos.domain.portfolio.SessionChange
import com.kodetech.investimentos.ui.ativos.AssetSort
import com.kodetech.investimentos.ui.ativos.sortAndFilter
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertEquals

class P4AppTest {
    private fun v(id: String, nome: String, classe: AssetClass, valor: String, custo: String, session: String? = null, open: Boolean = true) =
        AssetValuation(
            Asset(id, classe, nome, id), BigDecimal(valor), BigDecimal(custo), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            null, null, null, null, false, false, null,
            session?.let { SessionChange(LocalDate.of(2026, 12, 16), BigDecimal(it), BigDecimal.ZERO, false) }, open,
        )

    private val vs = listOf(
        v("a", "beta", AssetClass.ACOES, "100", "150", "-1"),
        v("b", "Alfa", AssetClass.CDB_LC, "300", "290"),
        v("c", "gama", AssetClass.FII, "200", "100", "2"),
        v("d", "zeta", AssetClass.ACOES, "0", "0", open = false),
    )

    @Test fun `INV-RF09_1 sorts and filters held assets`() {
        assertEquals(listOf("b", "c", "a"), sortAndFilter(vs, AssetSort.VALOR, null).map { it.asset.id })
        assertEquals(listOf("c", "b", "a"), sortAndFilter(vs, AssetSort.RESULTADO, null).map { it.asset.id })
        assertEquals(listOf("c", "a", "b"), sortAndFilter(vs, AssetSort.PREGAO, null).map { it.asset.id })
        assertEquals(listOf("b", "a", "c"), sortAndFilter(vs, AssetSort.NOME, null).map { it.asset.id })
        assertEquals(listOf("a"), sortAndFilter(vs, AssetSort.VALOR, AssetClass.ACOES).map { it.asset.id })
    }
}
