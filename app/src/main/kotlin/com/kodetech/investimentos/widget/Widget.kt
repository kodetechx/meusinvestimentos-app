package com.kodetech.investimentos.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.MainActivity
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.ThemeMode
import com.kodetech.investimentos.domain.money.formatBrl
import com.kodetech.investimentos.domain.money.formatBrlSigned
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.domain.portfolio.EvolutionRange
import com.kodetech.investimentos.domain.portfolio.evolution
import com.kodetech.investimentos.ui.carteira.PortfolioState
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.theme.DarkTokens
import com.kodetech.investimentos.ui.theme.LightTokens
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * INV-BR-46 WidgetSnapshot: what the widget shows. Built in memory from the encrypted database each time;
 * no plaintext copy of the amounts is written anywhere.
 */
data class WidgetSnapshot(
    val patrimonio: BigDecimal,
    val bolsaValor: BigDecimal?,
    val bolsaPct: BigDecimal?,
    val bolsaData: LocalDate?,
    /** Up to 4 held tickers with a last-session change, largest position first ([INV-OQ-12]). */
    val tickers: List<Pair<String, BigDecimal>>,
    /** INV-BR-47: discreet mode on, or "Mostrar valores no widget" off. */
    val hideValues: Boolean,
    /** Result of everything ever held, as on Carteira (INV-BR-21), and what the portfolio earned this month. */
    val resultado: BigDecimal = BigDecimal.ZERO,
    val resultadoPct: BigDecimal? = null,
    val mes: BigDecimal = BigDecimal.ZERO,
    val mesPct: BigDecimal? = null,
    val proventosMes: BigDecimal = BigDecimal.ZERO,
    /** Patrimônio over the last month, as Carteira's 1M chart; drawn as a line, never as amounts. */
    val linha: List<BigDecimal> = emptyList(),
    val today: LocalDate = LocalDate.now(),
) {
    companion object {
        fun of(st: PortfolioState?, s: Settings): WidgetSnapshot? {
            if (st == null || st.open.isEmpty()) return null
            val sum = st.summary
            val tickers = st.open.filter { it.session != null }.sortedByDescending { it.valor }.take(4)
                .map { it.asset.codigo to it.session!!.pct }
            val linha = st.valuator.evolution(st.valuations.map { it.asset }, st.entriesByAsset, EvolutionRange.M1, st.today).map { it.patrimonio }
            return WidgetSnapshot(sum.patrimonio, sum.bolsaValor, sum.bolsaPct, sum.bolsaData, tickers, s.discreet || !s.widgetValues,
                sum.resultado, sum.resultadoPct, sum.rendeuNoMes, sum.rendeuNoMesPct, sum.proventosMes, linha, st.today)
        }
    }
}

/** The widget's texts; kept apart from RemoteViews so tests can read them (INV-T-47-01). */
data class WidgetLines(
    val patrimonio: String,
    /** Small size: no cents, so it fits two cells. */
    val patrimonioCurto: String,
    val resultado: String,
    /** Chips: the month and the last session in %, this month's income. */
    val mes: String,
    val bolsa: String?,
    val proventos: String,
    /** Small size: "+ 0,80% no mês". */
    val mesCurto: String,
    /** Header: the date of the data, the last session when there is one. */
    val data: String,
    val tickers: List<Pair<String, String>>,
) {
    fun all(): String = (listOfNotNull(patrimonio, patrimonioCurto, resultado, mes, bolsa, proventos, mesCurto, data) +
        tickers.flatMap { listOf(it.first, it.second) }).joinToString("\n")

    companion object {
        fun of(ctx: Context, s: WidgetSnapshot): WidgetLines {
            val hidden = ctx.getString(R.string.wid_oculto)
            // hidden values keep only the percentage, so the widget still says whether things went up or down
            fun money(v: BigDecimal) = if (s.hideValues) hidden else formatBrl(v)
            fun pctOr(v: BigDecimal, pct: BigDecimal?) = pct?.let(::formatPctSigned) ?: if (s.hideValues) hidden else formatBrlSigned(v)
            val resultado = s.resultadoPct?.let(::formatPctSigned).let { p ->
                if (s.hideValues) p ?: hidden else formatBrlSigned(s.resultado) + (p?.let { " ($it)" } ?: "")
            }
            val mes = pctOr(s.mes, s.mesPct)
            return WidgetLines(
                patrimonio = money(s.patrimonio),
                patrimonioCurto = money(s.patrimonio.setScale(0, RoundingMode.DOWN)).removeSuffix(",00"),
                resultado = resultado,
                mes = mes,
                bolsa = s.bolsaValor?.let { pctOr(it, s.bolsaPct) },
                proventos = money(s.proventosMes),
                mesCurto = ctx.getString(R.string.wid_mes_curto, mes),
                data = ctx.getString(R.string.wid_dados, (s.bolsaData ?: s.today).br().substring(0, 5)),
                tickers = s.tickers.map { (t, p) -> t to formatPctSigned(p) },
            )
        }
    }
}

enum class WidgetSize { SMALL, MEDIUM, LARGE }

/** Pushes the current snapshot to every placed widget. */
object WidgetUpdater {
    private val providers = mapOf(
        SmallWidget::class.java to WidgetSize.SMALL,
        MediumWidget::class.java to WidgetSize.MEDIUM,
        LargeWidget::class.java to WidgetSize.LARGE,
    )

    fun ids(ctx: Context): Map<Class<out PortfolioWidgetBase>, IntArray> {
        val m = AppWidgetManager.getInstance(ctx)
        return providers.keys.associateWith { m.getAppWidgetIds(ComponentName(ctx, it)) }.filterValues { it.isNotEmpty() }
    }

    fun push(ctx: Context, snap: WidgetSnapshot?, theme: ThemeMode) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val m = AppWidgetManager.getInstance(ctx)
        ids.forEach { (cls, list) -> m.updateAppWidget(list, views(ctx, snap, theme, providers.getValue(cls))) }
    }

    /**
     * The 30-day line as a bitmap: RemoteViews has no view that draws a path. Drawn at the ImageView's own
     * size (96×40 dp) and the screen's density, so it is as sharp as the text.
     */
    internal fun line(ctx: Context, values: List<BigDecimal>, color: Int): Bitmap? {
        if (values.size < 2) return null
        val dp = ctx.resources.displayMetrics.density
        val w = (96 * dp).toInt()
        val h = (40 * dp).toInt()
        val stroke = 2.5f * dp
        val min = values.min().toFloat()
        val span = values.max().toFloat() - min
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = stroke + i * (w - 2 * stroke) / (values.size - 1)
            // a flat month sits in the middle, not on the floor
            val y = if (span == 0f) h / 2f else h - stroke - (v.toFloat() - min) / span * (h - 2 * stroke)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawPath(path, paint) }
    }

    internal fun views(ctx: Context, snap: WidgetSnapshot?, theme: ThemeMode, size: WidgetSize): RemoteViews {
        val dark = when (theme) {
            ThemeMode.ESCURO -> true
            ThemeMode.CLARO -> false
            ThemeMode.SISTEMA -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        val t = if (dark) DarkTokens else LightTokens
        val text = t.text.toArgb()
        val text2 = t.text2.toArgb()
        val v = RemoteViews(ctx.packageName, R.layout.widget)
        v.setInt(R.id.w_bg, "setColorFilter", t.surface.toArgb())
        // the app opens on Carteira, behind the lock if it is on
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        fun visible(id: Int, on: Boolean) = v.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
        fun put(id: Int, s: String, color: Int) { v.setTextViewText(id, s); v.setTextColor(id, color) }
        fun signColor(x: BigDecimal?) = (if (x == null || x.signum() == 0) t.text2 else if (x.signum() < 0) t.down else t.up).toArgb()
        val small = size == WidgetSize.SMALL
        val large = size == WidgetSize.LARGE
        listOf(R.id.w_title to text, R.id.w_date to text2, R.id.w_label to text2).forEach { (id, c) -> v.setTextColor(id, c) }
        visible(R.id.w_head, !small)
        visible(R.id.w_label, small)
        if (snap == null) {
            put(R.id.w_value, "", text)
            put(R.id.w_resultado, ctx.getString(R.string.wid_vazio), text2)
            listOf(R.id.w_spark, R.id.w_chips, R.id.w_div, R.id.w_ticks1, R.id.w_ticks2).forEach { visible(it, false) }
            v.setTextViewText(R.id.w_date, "")
            return v
        }
        val l = WidgetLines.of(ctx, snap)
        put(R.id.w_date, l.data, text2)
        put(R.id.w_value, if (small) l.patrimonioCurto else l.patrimonio, text)
        // the small size trades the all-time result for the month, which moves day to day
        if (small) put(R.id.w_resultado, l.mesCurto, signColor(snap.mes)) else put(R.id.w_resultado, l.resultado, signColor(snap.resultado))

        val bmp = if (small) null else line(ctx, snap.linha, t.chart1.toArgb())
        visible(R.id.w_spark, bmp != null)
        if (bmp != null) {
            v.setImageViewBitmap(R.id.w_spark, bmp)
            v.setContentDescription(R.id.w_spark, ctx.getString(R.string.wid_linha))
        }

        visible(R.id.w_chips, !small)
        val chips = listOf(
            Triple(R.id.w_c1, R.string.wid_mes, l.mes to signColor(snap.mes)),
            Triple(R.id.w_c2, R.string.wid_bolsa_curto, (l.bolsa ?: "—") to signColor(snap.bolsaValor)),
            Triple(R.id.w_c3, R.string.wid_proventos, l.proventos to text),
        )
        val labels = listOf(R.id.w_c1_l, R.id.w_c2_l, R.id.w_c3_l)
        val bgs = listOf(R.id.w_c1_bg, R.id.w_c2_bg, R.id.w_c3_bg)
        chips.forEachIndexed { i, (id, label, value) ->
            put(labels[i], ctx.getString(label), text2)
            put(id, value.first, value.second)
            v.setInt(bgs[i], "setColorFilter", t.surface2.toArgb())
        }

        val ticks = large && l.tickers.isNotEmpty()
        visible(R.id.w_div, ticks)
        v.setInt(R.id.w_div, "setBackgroundColor", t.border.toArgb())
        visible(R.id.w_ticks1, ticks)
        visible(R.id.w_ticks2, ticks && l.tickers.size > 2)
        val cells = listOf(R.id.w_r1, R.id.w_r2, R.id.w_r3, R.id.w_r4)
        val names = listOf(R.id.w_t1, R.id.w_t2, R.id.w_t3, R.id.w_t4)
        val pcts = listOf(R.id.w_p1, R.id.w_p2, R.id.w_p3, R.id.w_p4)
        cells.forEachIndexed { i, cell ->
            val item = l.tickers.getOrNull(i)
            // a lone ticker in a row keeps its half, so columns stay aligned
            v.setViewVisibility(cell, if (item != null) View.VISIBLE else View.INVISIBLE)
            if (item != null) {
                put(names[i], item.first, text)
                put(pcts[i], item.second, signColor(snap.tickers[i].second))
            }
        }
        return v
    }
}

/** Shared by the three sizes: the system asks (placement, reboot) → recompute from the database. */
abstract class PortfolioWidgetBase : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as InvestimentosApp
        app.startWidgetFeed()
        val pending: PendingResult? = goAsync()
        app.scope.launch { try { app.refreshWidgets() } finally { pending?.finish() } }
    }
}

class SmallWidget : PortfolioWidgetBase()
class MediumWidget : PortfolioWidgetBase()
class LargeWidget : PortfolioWidgetBase()
