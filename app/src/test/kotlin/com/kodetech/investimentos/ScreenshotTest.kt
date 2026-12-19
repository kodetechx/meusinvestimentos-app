package com.kodetech.investimentos

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.kodetech.investimentos.data.market.Source
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.ui.ativos.AssetDetailScreen
import com.kodetech.investimentos.ui.carteira.CarteiraScreen
import com.kodetech.investimentos.ui.carteira.portfolioState
import com.kodetech.investimentos.ui.rendimentos.MonthlyYieldChart
import com.kodetech.investimentos.ui.shell.StatusBar
import com.kodetech.investimentos.ui.shell.StatusBarState
import com.kodetech.investimentos.ui.theme.InvestimentosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.MarketRepository
import com.kodetech.investimentos.data.backup.BackupRepository
import com.kodetech.investimentos.data.toDomain
import com.kodetech.investimentos.dev.DemoSeed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Screens that read the clock through their ViewModel must not change with the day the test runs. */
class ScreenshotApp : TestApp() {
    override val clock: java.time.Clock = java.time.Clock.fixed(Instant.parse("2026-12-16T22:00:00Z"), java.time.ZoneOffset.UTC)
}

/**
 * INV-T-P6-02 and INV-T-62-01: pixel comparison against the owner-approved images in src/test/screenshots.
 * Re-record after an approved visual change with `gradlew :app:recordRoborazziDebug`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = ScreenshotApp::class, qualifiers = "w411dp-h2000dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 12, 16)
    private fun cents(c: Long) = BigDecimal.valueOf(c, 2)

    /** §14.3: the debug `dev` seed, loaded through the restore path like the demo button does. */
    private val seeded by lazy {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<ScreenshotApp>()
            BackupRepository(app.database).replaceAll(DemoSeed.content(today, Instant.parse("2026-12-16T22:00:00Z")))
            portfolioState(
                app.database.assets().all().map { it.toDomain() }, app.database.entries().all().map { it.toDomain() },
                MarketRepository(app.database).marketData.first(), today, BusinessCalendar(),
            )
        }
    }

    private val months = (1..12).map { m ->
        YearMonth.of(2026, m) to cents(listOf(4210L, 3880L, -1250L, 5120L, 4470L, 2990L, -6230L, 5810L, 6020L, 4100L, 7360L, 3950L)[m - 1])
    }
    private val empty by lazy { portfolioState(emptyList(), emptyList(), MarketData(), today, BusinessCalendar()) }

    private fun shoot(name: String, fontScale: Float = 1f, ready: String? = null, content: @Composable () -> Unit) {
        for (dark in listOf(false, true)) {
            compose.setContentOnce(dark, fontScale, content)
            ready?.let { t -> compose.waitUntil(10_000) { compose.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() } }
            compose.waitForIdle()
            compose.accessibilityProblems().let { kotlin.test.assertTrue(it.isEmpty(), "$name: $it") }
            compose.onRoot().captureRoboImage("src/test/screenshots/${name}_${if (dark) "escuro" else "claro"}.png")
        }
    }

    // createComposeRule allows one setContent per test, so each variant re-sets through a state holder.
    private var holder: androidx.compose.runtime.MutableState<Triple<Boolean, Float, @Composable () -> Unit>>? = null
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.setContentOnce(dark: Boolean, fontScale: Float, content: @Composable () -> Unit) {
        holder?.let { it.value = Triple(dark, fontScale, content); return }
        val h = androidx.compose.runtime.mutableStateOf(Triple(dark, fontScale, content)).also { holder = it }
        setContent {
            val (d, f, c) = h.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, f)) {
                InvestimentosTheme(dark = d) { Surface { androidx.compose.runtime.key(c) { c() } } }
            }
        }
    }

    @Test fun `INV-T-P6-02 carteira charts`() = shoot("P6_carteira", ready = "Evolução") { CarteiraScreen(seeded) }

    @Test fun `carteira organizer`() = shoot("carteira_organizar") { CarteiraScreen(seeded, organizing = true) }

    @Test fun `carteira organizer at 200% font`() = shoot("carteira_organizar_fonte200", 2f) { CarteiraScreen(seeded, organizing = true) }

    @Test fun `INV-T-P6-02 asset price chart`() =
        shoot("P6_detalhe_PETR4", ready = "Cotação") { AssetDetailScreen(seeded, "d-petr4", {}, { _, _ -> }, {}, {}) }

    private val app get() = ApplicationProvider.getApplicationContext<ScreenshotApp>()

    @Test fun `yields screen`() {
        seeded
        shoot("rendimentos", ready = "Em dezembro") {
            com.kodetech.investimentos.ui.rendimentos.YieldsScreen(androidx.lifecycle.viewmodel.compose.viewModel { com.kodetech.investimentos.ui.rendimentos.YieldsViewModel(app) }, {}, {})
        }
    }

    @Test fun `history screen`() {
        seeded
        shoot("historico", ready = "Ajuste de saldo") {
            com.kodetech.investimentos.ui.historico.HistoryScreen(androidx.lifecycle.viewmodel.compose.viewModel { com.kodetech.investimentos.ui.historico.HistoryViewModel(app) }, androidx.compose.material3.SnackbarHostState(), onEdit = {})
        }
    }

    @Test fun `quotes screen`() {
        seeded
        shoot("cotacoes", ready = "Seus ativos") {
            com.kodetech.investimentos.ui.cotacoes.QuotesScreen(androidx.lifecycle.viewmodel.compose.viewModel { com.kodetech.investimentos.ui.cotacoes.QuotesViewModel(app) })
        }
    }

    @Test fun `entry form`() {
        seeded
        val token = Any()
        shoot("lancamento", ready = "PETR4") {
            val vm = androidx.lifecycle.viewmodel.compose.viewModel { com.kodetech.investimentos.ui.lancamento.EntryFormViewModel(app) }
            vm.open(token, null, "d-petr4", com.kodetech.investimentos.domain.entries.EntryType.COMPRA)
            com.kodetech.investimentos.ui.lancamento.EntryFormScreen(vm, onClose = {})
        }
    }

    @Test fun `settings and export`() {
        val settings = runBlocking { app.settings.settings.first() }
        shoot("ajustes") {
            com.kodetech.investimentos.ui.ajustes.SettingsScreen(settings, app.settings, lockAvailable = true, backupDue = false, onExport = {}, onDemo = {})
        }
        shoot("exportar") {
            com.kodetech.investimentos.ui.ajustes.ExportScreen(androidx.lifecycle.viewmodel.compose.viewModel { com.kodetech.investimentos.ui.ajustes.ExportViewModel(app) }, settings, androidx.compose.material3.SnackbarHostState())
        }
    }

    @Test fun `onboarding and lock`() {
        shoot("onboarding") { com.kodetech.investimentos.ui.onboarding.Onboarding(lockAvailable = true) { _, _ -> } }
        shoot("bloqueio") { com.kodetech.investimentos.ui.lock.LockScreen(onUnlock = {}) }
    }

    @Test fun `asset list`() = shoot("ativos") { com.kodetech.investimentos.ui.ativos.AssetsScreen(seeded, BusinessCalendar(), onOpen = {}) }

    @Test fun `INV-T-P6-02 monthly yield chart`() = shoot("P6_rendimento_mes") { MonthlyYieldChart(months) }

    @Test fun `INV-T-62-01 empty state`() {
        shoot("P10_vazio") { androidx.compose.runtime.CompositionLocalProvider(com.kodetech.investimentos.ui.shell.LocalEmptyActions provides ({} to {})) { CarteiraScreen(empty) } }
        shoot("P10_vazio_fonte200", 2f) { androidx.compose.runtime.CompositionLocalProvider(com.kodetech.investimentos.ui.shell.LocalEmptyActions provides ({} to {})) { CarteiraScreen(empty) } }
    }

    @Test fun `INV-T-62-01 loading, offline and error bars`() {
        val offline = StatusBarState.Offline(Instant.parse("2026-12-16T21:42:00Z"))
        val failed = StatusBarState.Failed(listOf(Source.B3, Source.CVM))
        for ((suffix, scale) in listOf("" to 1f, "_fonte200" to 2f)) {
            shoot("P10_carregando_offline$suffix", scale) { Column { StatusBar(offline) {}; CarteiraScreen(null) } }
            shoot("P10_erro$suffix", scale, ready = "Evolução") { Column { StatusBar(failed) {}; CarteiraScreen(seeded) } }
        }
    }
}
