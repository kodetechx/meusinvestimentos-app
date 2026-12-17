package com.kodetech.investimentos

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.db.DailyFetchLogEntity
import com.kodetech.investimentos.data.market.Source
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.ui.ativos.AssetsScreen
import com.kodetech.investimentos.ui.carteira.CarteiraScreen
import com.kodetech.investimentos.ui.carteira.portfolioState
import com.kodetech.investimentos.ui.historico.HistoryScreen
import com.kodetech.investimentos.ui.historico.HistoryViewModel
import com.kodetech.investimentos.ui.rendimentos.YieldsScreen
import com.kodetech.investimentos.ui.rendimentos.YieldsViewModel
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.ui.shell.StatusBar
import com.kodetech.investimentos.ui.shell.StatusBarState
import com.kodetech.investimentos.ui.shell.statusBar
import com.kodetech.investimentos.ui.theme.InvestimentosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class P10StatesTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private fun log(src: String, day: Int, status: String, at: String? = null) =
        DailyFetchLogEntity(src, LocalDate.of(2026, 12, day), status, 1, at?.let(Instant::parse))

    @Test fun `which bar shows`() {
        val logs = listOf(log("B3", 15, "OK", "2026-12-15T21:31:00Z"), log("B3", 16, "ERROR"), log("BCB", 16, "OK", "2026-12-16T21:40:00Z"))
        assertEquals(StatusBarState.Offline(Instant.parse("2026-12-16T21:40:00Z")), statusBar(false, logs))
        assertEquals(StatusBarState.Failed(listOf(Source.B3)), statusBar(true, logs))
        assertNull(statusBar(true, logs.filter { it.status == "OK" }))
        // an old error followed by a success is not shown
        assertNull(statusBar(true, listOf(log("B3", 15, "ERROR"), log("B3", 16, "OK", "2026-12-16T21:31:00Z"))))
    }

    @Test fun `INV-T-62-01 empty, loading, offline and error states on every tab, light and dark`() {
        val empty = portfolioState(emptyList(), emptyList(), MarketData(), LocalDate.of(2026, 12, 16), BusinessCalendar())
        val history = HistoryViewModel(app)
        val yields = YieldsViewModel(app)
        var tab by mutableIntStateOf(0)
        var dark by androidx.compose.runtime.mutableStateOf(false)
        var bar by androidx.compose.runtime.mutableStateOf<StatusBarState?>(null)
        var retried = 0
        compose.setContent {
            InvestimentosTheme(dark = dark) {
                androidx.compose.foundation.layout.Column {
                    StatusBar(bar, onRetry = { retried++ })
                    when (tab) {
                        0 -> CarteiraScreen(empty)
                        1 -> AssetsScreen(empty, BusinessCalendar(), onOpen = {})
                        2 -> YieldsScreen(yields, onOpenAsset = {}, onLaunchIncome = {})
                        3 -> HistoryScreen(history, SnackbarHostState(), onEdit = {})
                        else -> CarteiraScreen(null)
                    }
                }
            }
        }
        for (d in listOf(false, true)) {
            dark = d
            for (i in 0..3) {
                tab = i
                compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Nenhum investimento ainda") > 0 }
            }
            tab = 4
            compose.onNodeWithContentDescription("Carregando").assertExists()
            bar = StatusBarState.Offline(Instant.parse("2026-12-16T21:42:00Z"))
            compose.onNodeWithText("Sem conexão · dados de 16/12 18:42").assertExists()
            bar = StatusBarState.Failed(listOf(Source.B3, Source.CVM))
            compose.onNodeWithText("Não foi possível atualizar: B3 (fechamento), CVM (cotas de fundos). Seus lançamentos e os últimos valores continuam aqui.").assertExists()
            compose.onNodeWithText("Tentar novamente").performClick()
            bar = null
        }
        assertEquals(2, retried)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(t: String) =
        onAllNodes(androidx.compose.ui.test.hasText(t)).fetchSemanticsNodes().size
}
