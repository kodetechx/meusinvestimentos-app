package com.kodetech.investimentos

import android.content.pm.PackageManager
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.privacy.DataWipe
import com.kodetech.investimentos.data.privacy.ErrorLog
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.calendar.today
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.valuation.DatedSeries
import com.kodetech.investimentos.ui.ativos.AssetsScreen
import com.kodetech.investimentos.ui.carteira.CarteiraScreen
import com.kodetech.investimentos.ui.carteira.portfolioState
import com.kodetech.investimentos.ui.common.Discreet
import com.kodetech.investimentos.ui.historico.HistoryScreen
import com.kodetech.investimentos.ui.historico.HistoryViewModel
import com.kodetech.investimentos.ui.rendimentos.YieldsScreen
import com.kodetech.investimentos.ui.rendimentos.YieldsViewModel
import com.kodetech.investimentos.ui.theme.InvestimentosTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.math.BigDecimal
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class P9PrivacyTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private fun bd(s: String) = BigDecimal(s)

    @After fun reset() { Discreet.on = false }

    private suspend fun seed() {
        val t = today(app.clock)
        app.portfolio.save(Asset("k", AssetClass.FII, "Kinea Renda Imobiliária", "KNRI11"),
            Entry("e1", "k", t.minusDays(40), EntryType.COMPRA, bd("1500.00"), bd("10"), bd("150")))
        app.portfolio.save(Asset("c", AssetClass.CDB_LC, "CDB Banco Exemplo", "CDBEX"),
            Entry("e2", "c", t.minusDays(10), EntryType.APLICACAO, bd("2718.28")))
        app.portfolio.save(Asset("k", AssetClass.FII, "Kinea Renda Imobiliária", "KNRI11"), Entry("e3", "k", t.minusDays(5), EntryType.PROVENTO, bd("11.00")))
    }

    @Test fun `INV-T-57-01 discreet mode leaves no R$ followed by a digit on the four tabs`() = runBlocking {
        seed()
        val t = today(app.clock)
        val state = portfolioState(app.portfolio.assets.first(), app.portfolio.entries.first(),
            MarketData(closes = mapOf("KNRI11" to DatedSeries(mapOf(t.minusDays(1) to bd("147.39"))))), t, BusinessCalendar())
        val history = HistoryViewModel(app)
        val yields = YieldsViewModel(app)
        var tab by androidx.compose.runtime.mutableIntStateOf(0)
        Discreet.on = true
        compose.setContent {
            InvestimentosTheme(dark = false) {
                when (tab) {
                    0 -> CarteiraScreen(state)
                    1 -> AssetsScreen(state, BusinessCalendar(), onOpen = {})
                    2 -> YieldsScreen(yields, onOpenAsset = {}, onLaunchIncome = {})
                    else -> HistoryScreen(history, SnackbarHostState(), onEdit = {})
                }
            }
        }
        val leak = Regex("R\\$[ \u00A0]\\d") // amounts may use a non-breaking space
        for (i in 0..3) {
            tab = i
            compose.waitForIdle()
            compose.waitUntil(5_000) { texts().any { "•" in it } }
            val all = texts()
            assertTrue(all.none { leak.containsMatchIn(it) }, "tab $i: " + all.filter { leak.containsMatchIn(it) })
        }
        // and the amounts come back when it is turned off
        Discreet.on = false
        compose.waitForIdle()
        assertTrue(texts().any { leak.containsMatchIn(it) })
    }

    private fun texts(): List<String> = compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
        (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
            (n.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()) +
            listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
    }

    @Test fun `INV-T-54-01 only the allowed permissions and no tracking library`() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val platform = info.requestedPermissions!!.filter { it.startsWith("android.permission.") }.toSet()
        assertEquals(setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.USE_BIOMETRIC", "android.permission.USE_FINGERPRINT"), platform)
        // the app's own runtime classpath (same dependencies as release)
        val banned = Regex("firebase|crashlytics|analytics|sentry|bugsnag|appsflyer|amplitude|mixpanel|segment|play-services-ads|gms|facebook|adjust|onesignal|newrelic|datadog", RegexOption.IGNORE_CASE)
        val jars = System.getProperty("java.class.path").split(File.pathSeparator).map { File(it).name }
        assertTrue(jars.size > 20)
        assertEquals(emptyList(), jars.filter { banned.containsMatchIn(it) && !it.startsWith("robolectric") })
    }

    @Test fun `INV-T-55-01 wipe leaves no database, key file, settings or cache`() = runBlocking {
        val ctx = app
        // a real on-disk database (the in-memory one leaves no file to check)
        val db = androidx.room.Room.databaseBuilder(ctx, AppDatabase::class.java, AppDatabase.FILE).build()
        db.assets().all()
        app.settings.setOnboardingDone()
        File(ctx.cacheDir, "exports").apply { mkdirs(); File(this, "a.pdf").writeText("x") }
        File(ctx.noBackupFilesDir, "db.key").writeText("wrapped")
        File(ctx.filesDir, "erros.log").writeText("x")
        assertTrue(ctx.getDatabasePath(AppDatabase.FILE).exists())
        assertTrue(app.settings.settings.first().onboardingDone)

        app.settings.clear()
        DataWipe.run(ctx, db)

        assertFalse(ctx.getDatabasePath(AppDatabase.FILE).exists())
        assertFalse(File(ctx.noBackupFilesDir, "db.key").exists())
        assertEquals(emptyList(), ctx.cacheDir.listFiles()!!.toList())
        assertEquals(emptyList(), ctx.filesDir.listFiles()!!.toList())
        // onboarding shows again: the gate reads this flag
        assertFalse(app.settings.settings.first().onboardingDone)
        assertEquals(Settings().copy(), app.settings.settings.first())
    }

    @Test fun `INV-T-58-01 logs and the error log carry no amount or asset name`() = runBlocking {
        ShadowLog.clear()
        seed()
        val log = ErrorLog(File(app.filesDir, "erros-teste.log"), Clock.systemUTC())
        log.record("exportar", IllegalStateException("KNRI11 vale R$ 1.500,00"))
        repeat(600) { log.record("cotacoes", RuntimeException()) }
        assertEquals(ErrorLog.MAX, log.text().trimEnd().lines().size)
        val captured = ShadowLog.getLogs().joinToString("\n") { it.tag + " " + it.msg + " " + (it.throwable?.message ?: "") } + log.text()
        listOf("KNRI11", "Kinea", "CDBEX", "1500", "1.500", "2718", "2.718").forEach { w -> assertFalse(w in captured, captured.lines().filter { w in it }.take(3).joinToString(" | ")) }
    }

    @Test fun `INV-BR-58 no logging calls in the app, data or domain sources`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val offenders = listOf("app", "data", "domain").flatMap { m -> File(root, "$m/src/main").walk().filter { it.extension == "kt" }.toList() }
            .filter { f -> Regex("""\bLog\.[vdiwe]\(|println\(|printStackTrace\(""").containsMatchIn(f.readText()) }
        assertEquals(emptyList(), offenders.map { it.name })
    }
}
