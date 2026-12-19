package com.kodetech.investimentos

import com.github.takahirom.roborazzi.captureRoboImage
import android.appwidget.AppWidgetManager
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.valuation.DatedSeries
import com.kodetech.investimentos.ui.carteira.portfolioState
import com.kodetech.investimentos.widget.MediumWidget
import com.kodetech.investimentos.widget.WidgetLines
import com.kodetech.investimentos.widget.WidgetSnapshot
import com.kodetech.investimentos.widget.WidgetSize
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The real database key lives in the Android Keystore, which Robolectric lacks. */
open class TestApp : InvestimentosApp() {
    override val database by lazy { com.kodetech.investimentos.data.db.AppDatabase.inMemory(this) }

    // the start-up market update of a test that holds assets ends after that test and schedules the daily job;
    // without WorkManager set up, that failure landed in whichever test ran next
    override fun onCreate() {
        runCatching { androidx.work.WorkManager.initialize(this, androidx.work.Configuration.Builder().build()) }
        super.onCreate()
    }
}

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class)
class P8WidgetTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun d(s: String) = LocalDate.parse(s)
    private fun bd(s: String) = BigDecimal(s)

    private val assets = listOf(Asset("p", AssetClass.ACOES, "Petrobras PN", "PETR4"), Asset("k", AssetClass.FII, "Kinea", "KNRI11"))
    private val entries = listOf(
        Entry("1", "p", d("2026-12-01"), EntryType.COMPRA, bd("3900.00"), bd("100"), bd("39")),
        Entry("2", "k", d("2026-11-03"), EntryType.COMPRA, bd("1500.00"), bd("10"), bd("150")),
    )
    private val md = MarketData(closes = mapOf(
        "PETR4" to DatedSeries(mapOf(d("2026-12-15") to bd("39.04"), d("2026-12-16") to bd("38.91"))),
        "KNRI11" to DatedSeries(mapOf(d("2026-12-15") to bd("146.00"), d("2026-12-16") to bd("147.39"))),
    ))
    private val state = portfolioState(assets, entries, md, d("2026-12-16"), BusinessCalendar())

    @Test fun `INV-T-47-01 discreet mode leaves no digit after R$ and keeps percentages`() {
        val shown = WidgetLines.of(ctx, WidgetSnapshot.of(state, Settings())!!).all()
        assertContains(shown, "R$ 5.364,90")
        assertContains(shown, "PETR4")
        listOf(Settings(discreet = true), Settings(widgetValues = false)).forEach { s ->
            val text = WidgetLines.of(ctx, WidgetSnapshot.of(state, s)!!).all()
            assertFalse(Regex("""R\$\s*[\d−+-]""").containsMatchIn(text), text)
            assertContains(text, "%")
        }
    }

    @Test fun `widget shows result, month, income and a 30-day line, and the three sizes render`() {
        val snap = WidgetSnapshot.of(state, Settings())!!
        val l = WidgetLines.of(ctx, snap)
        assertContains(l.resultado, "%")
        assertContains(l.mes, "%")
        assertContains(l.mesCurto, "no mês")
        assertEquals("R$ 5.364", l.patrimonioCurto)
        assertEquals("dados de 16/12", l.data)
        assertTrue(snap.linha.size >= 2)
        assertNotNull(com.kodetech.investimentos.widget.WidgetUpdater.line(ctx, snap.linha, 0xFF2A7DE1.toInt()))
        val parent = android.widget.FrameLayout(ctx)
        val sizes = listOf(Triple(WidgetSize.SMALL, "pequeno", 160 to 90), Triple(WidgetSize.MEDIUM, "medio", 320 to 170), Triple(WidgetSize.LARGE, "grande", 320 to 230), Triple(WidgetSize.ALLOCATION, "alocacao", 320 to 170))
        sizes.forEach { (size, name, wh) ->
            listOf(com.kodetech.investimentos.data.ThemeMode.CLARO to "claro", com.kodetech.investimentos.data.ThemeMode.ESCURO to "escuro").forEach { (theme, t) ->
                val v = com.kodetech.investimentos.widget.WidgetUpdater.views(ctx, snap, theme, size).apply(ctx, parent)
                val dp = ctx.resources.displayMetrics.density
                v.measure(android.view.View.MeasureSpec.makeMeasureSpec((wh.first * dp).toInt(), android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec((wh.second * dp).toInt(), android.view.View.MeasureSpec.EXACTLY))
                v.layout(0, 0, v.measuredWidth, v.measuredHeight)
                val bmp = android.graphics.Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(bmp))
                bmp.captureRoboImage("src/test/screenshots/widget_${name}_$t.png")
            }
        }
    }

    @Test fun `medium widget lists up to 4 tickers by position size`() {
        val snap = WidgetSnapshot.of(state, Settings())!!
        assertEquals(listOf("PETR4", "KNRI11"), snap.tickers.map { it.first })
        assertEquals(d("2026-12-16"), snap.bolsaData)
    }

    @Test fun `INV-T-46-01 a saved entry reaches the placed widget within 5 s`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        val m = AppWidgetManager.getInstance(ctx)
        val id = shadowOf(m).createWidget(MediumWidget::class.java, R.layout.widget)
        app.startWidgetFeed()
        app.portfolio.save(Asset("x", AssetClass.CDB_LC, "CDB X", "CDBX"), Entry("e", "x", d("2026-12-01"), EntryType.APLICACAO, bd("1234.00")))
        val value = withTimeout(5_000) {
            var text: String
            do {
                kotlinx.coroutines.delay(100)
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                val view = shadowOf(m).getViewFor(id)
                text = view.findViewById<TextView>(R.id.w_value).text.toString()
            } while (!text.startsWith("R$ 1.2"))
            text
        }
        assertNotNull(value)
        Unit
    }
}
