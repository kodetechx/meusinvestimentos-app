package com.kodetech.investimentos

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.MarketRepository
import com.kodetech.investimentos.data.backup.BackupRepository
import com.kodetech.investimentos.data.toDomain
import com.kodetech.investimentos.dev.DemoSeed
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.ui.carteira.portfolioState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** §14.3 dev seed (debug source set). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class DemoSeedTest {
    private val today = LocalDate.of(2026, 12, 16)
    private val now = Instant.parse("2026-12-16T22:00:00Z")

    @Test fun `seed covers every class over 24 months and is deterministic`() {
        val c = DemoSeed.content(today, now)
        assertEquals(18, c.assets.size)
        assertEquals(AssetClass.entries.map { it.name }.toSet(), c.assets.map { it.classe }.toSet())
        assertEquals(today.withDayOfMonth(1).minusMonths(23), c.entries.minOf { it.data }.withDayOfMonth(1))
        assertTrue(c.entries.none { it.data.isAfter(today) })
        assertEquals(c, DemoSeed.content(today, now))
    }

    @Test fun `loaded through the restore path, every asset is valued from market data`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        BackupRepository(app.database).replaceAll(DemoSeed.content(today, now))
        val assets = app.database.assets().all().map { it.toDomain() }
        val entries = app.database.entries().all().map { it.toDomain() }
        val st = portfolioState(assets, entries, MarketRepository(app.database).marketData.first(), today, BusinessCalendar())
        assertEquals(18, st.open.size)
        val bad = st.open.filter { v -> v.semDados || v.valor.signum() <= 0 || (v.asset.classe != AssetClass.OUTRO && v.estimado) }
        assertTrue(bad.isEmpty(), "without proper market value: ${bad.map { it.asset.nome }}")
        assertTrue(st.summary.patrimonio > st.summary.investido, "a two-year demo should show a gain")
        assertTrue(entries.any { it.tipo == EntryType.VENDA } && entries.any { it.tipo == EntryType.PROVENTO })
    }

    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    @Test fun `the Ajustes button loads the demo`() {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        runBlocking { app.settings.run { setOnboardingDone(); setLock(false) } }
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ajustes")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Ajustes")).performClick()
            compose.onNodeWithText("Carregar dados de demonstração").performScrollTo().performClick()
            compose.onNodeWithText("Substituir pelos dados fictícios").performClick()
            // end-to-end flow only: the device bug (load cancelled with the dialog's scope) is a timing race Robolectric does not reproduce
            compose.waitUntil(15_000) { runBlocking { app.database.assets().all().size } == 18 }
            compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("investidos", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            // demo mode: the market update makes no request, so real prices never mix into the synthetic history
            assertTrue(runBlocking { app.settings.settings.first().demo })
            val report = runBlocking { app.updateMarket() }
            assertEquals(0, report.requestsMade)
            assertTrue(report.sources.isEmpty())
        }
    }

    @Test fun `release builds carry no seed`() {
        val stub = File("src/release/kotlin/com/kodetech/investimentos/dev/DemoSeed.kt").readText()
        assertTrue("available = false" in stub && "Asset(" !in stub)
    }
}
