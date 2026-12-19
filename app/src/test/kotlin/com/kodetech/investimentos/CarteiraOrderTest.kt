package com.kodetech.investimentos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.ui.carteira.CarteiraScreen
import com.kodetech.investimentos.ui.carteira.CarteiraSection
import com.kodetech.investimentos.ui.carteira.CarteiraSection.ALOCACAO_CLASSE
import com.kodetech.investimentos.ui.carteira.CarteiraSection.ALOCACAO_TIPO
import com.kodetech.investimentos.ui.carteira.CarteiraSection.EVOLUCAO
import com.kodetech.investimentos.ui.carteira.CarteiraSection.INDICADORES
import com.kodetech.investimentos.ui.carteira.CarteiraSection.RESUMO
import com.kodetech.investimentos.ui.carteira.carteiraOrder
import com.kodetech.investimentos.ui.carteira.portfolioState
import com.kodetech.investimentos.ui.theme.InvestimentosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertEquals

/** Carteira's sections in the user's order (lápis in the top bar). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class CarteiraOrderTest {
    @get:Rule val rule = createComposeRule()

    private val state = portfolioState(
        listOf(Asset("c", AssetClass.CDB_LC, "CDB X", "CDBX")),
        listOf(Entry("1", "c", LocalDate.parse("2026-11-03"), EntryType.APLICACAO, BigDecimal("1000.00"))),
        MarketData(), LocalDate.parse("2026-12-16"), BusinessCalendar(),
    )

    @Test fun `the saved order drops unknown names and appends sections it does not have`() {
        assertEquals(CarteiraSection.entries, carteiraOrder(emptyList()))
        assertEquals(listOf(EVOLUCAO, RESUMO, INDICADORES, ALOCACAO_TIPO, ALOCACAO_CLASSE), carteiraOrder(listOf("EVOLUCAO", "SUMIU", "RESUMO", "EVOLUCAO")))
    }

    private fun organizer(onOrder: (List<CarteiraSection>) -> Unit) = rule.setContent {
        InvestimentosTheme { CarteiraScreen(state, organizing = true, onOrder = onOrder) }
    }

    @Test fun `dragging a section down two rows moves it there, saved when the finger lifts`() {
        var saved: List<CarteiraSection>? = null
        organizer { saved = it }
        // a row is 64 dp plus an 8 dp gap
        rule.onNodeWithText("Resumo").performTouchInput {
            down(center)
            moveBy(Offset(0f, 72.dp.toPx()))
            moveBy(Offset(0f, 72.dp.toPx()))
            up()
        }
        assertEquals(listOf(INDICADORES, EVOLUCAO, RESUMO, ALOCACAO_TIPO, ALOCACAO_CLASSE), saved)
    }

    @Test fun `a second drag after the order came back from the settings still moves the rows`() {
        // the screen gets the saved order back, as the shell does through the settings
        var order by mutableStateOf<List<CarteiraSection>>(CarteiraSection.entries)
        rule.setContent { InvestimentosTheme { CarteiraScreen(state, order = order, organizing = true, onOrder = { order = it }) } }
        rule.onNodeWithText("Resumo").performTouchInput { down(center); moveBy(Offset(0f, 72.dp.toPx())); up() }
        rule.waitForIdle()
        rule.onNodeWithText("Alocação por classe").performCustomAccessibilityActionWithLabel("Mover para cima")
        rule.onNodeWithText("Evolução do patrimônio").performTouchInput { down(center); moveBy(Offset(0f, -72.dp.toPx())); moveBy(Offset(0f, -72.dp.toPx())); up() }
        rule.waitForIdle()
        assertEquals(listOf(EVOLUCAO, INDICADORES, RESUMO, ALOCACAO_CLASSE, ALOCACAO_TIPO), order)
    }

    @Test fun `TalkBack moves a section with Mover para baixo and Mover para cima`() {
        var saved: List<CarteiraSection>? = null
        organizer { saved = it }
        rule.onNodeWithText("Alocação por classe").performCustomAccessibilityActionWithLabel("Mover para cima")
        assertEquals(listOf(RESUMO, INDICADORES, EVOLUCAO, ALOCACAO_CLASSE, ALOCACAO_TIPO), saved)
        rule.onNodeWithText("Resumo").performCustomAccessibilityActionWithLabel("Mover para baixo")
        assertEquals(listOf(INDICADORES, RESUMO, EVOLUCAO, ALOCACAO_CLASSE, ALOCACAO_TIPO), saved)
    }
}
