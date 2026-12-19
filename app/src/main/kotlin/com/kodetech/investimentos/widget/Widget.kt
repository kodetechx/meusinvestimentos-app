package com.kodetech.investimentos.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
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
import com.kodetech.investimentos.ui.carteira.PortfolioState
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.theme.DarkTokens
import com.kodetech.investimentos.ui.theme.LightTokens
import kotlinx.coroutines.launch
import java.math.BigDecimal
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
) {
    companion object {
        fun of(st: PortfolioState?, s: Settings): WidgetSnapshot? {
            if (st == null || st.open.isEmpty()) return null
            val sum = st.summary
            val tickers = st.open.filter { it.session != null }.sortedByDescending { it.valor }.take(4)
                .map { it.asset.codigo to it.session!!.pct }
            return WidgetSnapshot(sum.patrimonio, sum.bolsaValor, sum.bolsaPct, sum.bolsaData, tickers, s.discreet || !s.widgetValues,
                sum.resultado, sum.resultadoPct, sum.rendeuNoMes, sum.rendeuNoMesPct)
        }
    }
}

/** The widget's texts; kept apart from RemoteViews so tests can read them (INV-T-47-01). */
data class WidgetLines(
    val patrimonio: String,
    val bolsa: String?,
    val tickers: List<Pair<String, String>>,
    val resultado: String = "",
    val mes: String = "",
) {
    fun all(): String = (listOfNotNull(patrimonio, resultado, mes, bolsa) + tickers.flatMap { listOf(it.first, it.second) }).joinToString("\n")

    companion object {
        fun of(ctx: Context, s: WidgetSnapshot): WidgetLines {
            val hidden = ctx.getString(R.string.wid_oculto)
            // hidden values keep only the percentage, so the widget still says whether things went up or down
            fun amount(v: BigDecimal, pct: BigDecimal?): String {
                val p = pct?.let(::formatPctSigned)
                return if (s.hideValues) p ?: hidden else formatBrlSigned(v) + (p?.let { " ($it)" } ?: "")
            }
            // the title of the tickers column: the day in %, the amount only when there is no %
            val bolsa = if (s.bolsaData != null && s.bolsaValor != null) {
                ctx.getString(R.string.wid_bolsa, s.bolsaData.br().substring(0, 5)) + ": " +
                    (s.bolsaPct?.let(::formatPctSigned) ?: if (s.hideValues) hidden else formatBrlSigned(s.bolsaValor))
            } else null
            return WidgetLines(
                if (s.hideValues) hidden else formatBrl(s.patrimonio),
                bolsa,
                s.tickers.map { (t, p) -> t to formatPctSigned(p) },
                amount(s.resultado, s.resultadoPct),
                amount(s.mes, s.mesPct),
            )
        }
    }
}

/** Pushes the current snapshot to every placed widget. */
object WidgetUpdater {
    private val providers = listOf(SmallWidget::class.java, MediumWidget::class.java)

    fun ids(ctx: Context): Map<Class<*>, IntArray> {
        val m = AppWidgetManager.getInstance(ctx)
        return providers.associateWith { m.getAppWidgetIds(ComponentName(ctx, it)) }.filterValues { it.isNotEmpty() }
    }

    fun push(ctx: Context, snap: WidgetSnapshot?, theme: ThemeMode) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val m = AppWidgetManager.getInstance(ctx)
        ids.forEach { (cls, list) -> m.updateAppWidget(list, views(ctx, snap, theme, medium = cls == MediumWidget::class.java)) }
    }

    internal fun views(ctx: Context, snap: WidgetSnapshot?, theme: ThemeMode, medium: Boolean): RemoteViews {
        val dark = when (theme) {
            ThemeMode.ESCURO -> true
            ThemeMode.CLARO -> false
            ThemeMode.SISTEMA -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        val t = if (dark) DarkTokens else LightTokens
        val v = RemoteViews(ctx.packageName, R.layout.widget)
        v.setInt(R.id.w_bg, "setColorFilter", t.surface.toArgb())
        v.setTextColor(R.id.w_label, t.text2.toArgb())
        v.setTextColor(R.id.w_value, t.text.toArgb())
        // the app opens on Carteira, behind the lock if it is on
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val rows = listOf(R.id.w_t1 to R.id.w_p1, R.id.w_t2 to R.id.w_p2, R.id.w_t3 to R.id.w_p3, R.id.w_t4 to R.id.w_p4)
        val rowIds = listOf(R.id.w_r1, R.id.w_r2, R.id.w_r3, R.id.w_r4)
        fun signColor(x: BigDecimal?) = (if (x == null || x.signum() == 0) t.text2 else if (x.signum() < 0) t.down else t.up).toArgb()
        fun show(id: Int, text: String?, color: Int) {
            v.setViewVisibility(id, if (text.isNullOrEmpty()) View.GONE else View.VISIBLE)
            v.setTextViewText(id, text.orEmpty())
            v.setTextColor(id, color)
        }
        if (snap == null) {
            v.setTextViewText(R.id.w_value, "")
            show(R.id.w_bolsa, ctx.getString(R.string.wid_vazio), t.text2.toArgb())
            listOf(R.id.w_resultado_l, R.id.w_resultado, R.id.w_mes_l, R.id.w_mes, R.id.w_right).forEach { v.setViewVisibility(it, View.GONE) }
            return v
        }
        val l = WidgetLines.of(ctx, snap)
        v.setTextViewText(R.id.w_value, l.patrimonio)
        show(R.id.w_resultado, l.resultado, signColor(snap.resultado))
        // the small size has room for patrimônio and the result only (its label too, on the medium)
        listOf(R.id.w_resultado_l, R.id.w_mes_l).forEach {
            v.setViewVisibility(it, if (medium) View.VISIBLE else View.GONE)
            v.setTextColor(it, t.text2.toArgb())
        }
        show(R.id.w_mes, if (medium) l.mes else null, signColor(snap.mes))
        v.setViewVisibility(R.id.w_bolsa, View.GONE)
        v.setViewVisibility(R.id.w_right, if (medium && l.tickers.isNotEmpty()) View.VISIBLE else View.GONE)
        show(R.id.w_hoje, l.bolsa, signColor(snap.bolsaValor))
        rowIds.forEachIndexed { i, row ->
            val item = l.tickers.getOrNull(i)
            v.setViewVisibility(row, if (item != null) View.VISIBLE else View.GONE)
            if (item != null) {
                v.setTextViewText(rows[i].first, item.first)
                v.setTextViewText(rows[i].second, item.second)
                v.setTextColor(rows[i].first, t.text.toArgb())
                v.setTextColor(rows[i].second, signColor(snap.tickers[i].second))
            }
        }
        return v
    }
}

/** Shared by both sizes: the system asks (placement, reboot) → recompute from the database. */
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
