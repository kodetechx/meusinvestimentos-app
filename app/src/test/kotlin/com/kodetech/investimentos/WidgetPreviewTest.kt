package com.kodetech.investimentos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.kodetech.investimentos.data.ThemeMode
import com.kodetech.investimentos.domain.assets.AssetGroup
import com.kodetech.investimentos.widget.WidgetSize
import com.kodetech.investimentos.widget.WidgetSnapshot
import com.kodetech.investimentos.widget.WidgetUpdater
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.LocalDate

/**
 * The pictures the Android widget picker shows (android:previewImage). Rendered from the real layout with a
 * fictitious portfolio, straight into res/drawable-nodpi: `recordRoborazziDebug` refreshes them, and the normal
 * test run fails if the widget changes and they were not re-recorded.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = "xxhdpi")
class WidgetPreviewTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun bd(s: String) = BigDecimal(s)

    // a month of patrimônio rising with small dips, fictitious
    private val linha = (0 until 30).map { i -> bd("130000").add(BigDecimal(i * 190 + listOf(0, -260, 120, -80, 310, -150)[i % 6])) }
    private val snap = WidgetSnapshot(
        patrimonio = bd("135981.48"), bolsaValor = bd("-271.84"), bolsaPct = bd("-0.76"), bolsaData = LocalDate.of(2026, 12, 18),
        tickers = listOf("PETR4" to bd("1.23"), "ITUB4" to bd("-1.16"), "BOVA11" to bd("0.57"), "XPLG11" to bd("0.81")),
        hideValues = false, resultado = bd("17819.05"), resultadoPct = bd("14.82"), mes = bd("1073.15"), mesPct = bd("0.80"),
        proventosMes = bd("73.60"), linha = linha, today = LocalDate.of(2026, 12, 18),
        grupos = listOf(AssetGroup.RENDA_FIXA to bd("36.45"), AssetGroup.OUTROS to bd("25.56"), AssetGroup.RENDA_VARIAVEL to bd("22.55"),
            AssetGroup.FUNDOS to bd("9.21"), AssetGroup.INTERNACIONAL to bd("3.39"), AssetGroup.CRIPTO to bd("2.84")),
    )

    @Test fun `widget picker previews`() {
        val parent = android.widget.FrameLayout(ctx)
        val dp = ctx.resources.displayMetrics.density
        listOf(
            Triple(WidgetSize.SMALL, "pequeno", 180 to 90), Triple(WidgetSize.MEDIUM, "medio", 330 to 170),
            Triple(WidgetSize.LARGE, "grande", 330 to 235), Triple(WidgetSize.ALLOCATION, "alocacao", 330 to 170),
        ).forEach { (size, name, wh) ->
            val v = WidgetUpdater.views(ctx, snap, ThemeMode.CLARO, size).apply(ctx, parent)
            v.measure(View.MeasureSpec.makeMeasureSpec((wh.first * dp).toInt(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec((wh.second * dp).toInt(), View.MeasureSpec.EXACTLY))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            val bmp = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
            bmp.captureRoboImage("src/main/res/drawable-nodpi/widget_preview_$name.png")
        }
    }
}
