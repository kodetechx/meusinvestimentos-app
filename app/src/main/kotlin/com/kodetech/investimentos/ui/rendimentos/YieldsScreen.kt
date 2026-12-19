package com.kodetech.investimentos.ui.rendimentos

import androidx.compose.foundation.layout.FlowRow
import com.kodetech.investimentos.ui.common.actionButton
import com.kodetech.investimentos.ui.common.brl
import com.kodetech.investimentos.ui.common.brlSigned
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.kodetech.investimentos.ui.common.AssetIcon
import com.kodetech.investimentos.ui.common.nbsp
import com.kodetech.investimentos.ui.common.HeroCard
import com.kodetech.investimentos.ui.common.Stat
import com.kodetech.investimentos.ui.common.Tiles
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.market.DailyUpdate
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.ui.charts.Bar
import com.kodetech.investimentos.ui.charts.BarChart
import com.kodetech.investimentos.ui.charts.ChartFrame
import com.kodetech.investimentos.ui.charts.slotColor
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.domain.portfolio.IncomeReminder
import com.kodetech.investimentos.ui.ativos.profileLine
import com.kodetech.investimentos.ui.carteira.dayMonth
import com.kodetech.investimentos.ui.carteira.resultColor
import com.kodetech.investimentos.ui.shell.EmptyState
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT_BR = Locale.forLanguageTag("pt-BR")
private val MONTH_NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM", PT_BR)
private val MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PT_BR)
fun YearMonth.monthName(): String = format(MONTH_NAME)
fun YearMonth.monthYear(): String = format(MONTH_YEAR).replaceFirstChar { it.titlecase(PT_BR) }

@Composable
fun YieldsScreen(
    vm: YieldsViewModel,
    onOpenAsset: (String) -> Unit,
    onLaunchIncome: (IncomeReminder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val st = s ?: run { com.kodetech.investimentos.ui.shell.Skeleton(modifier); return }
    if (!st.holdsAnything) { EmptyState(modifier); return }
    val m = st.month
    val tokens = LocalTokens.current
    var drag = 0f
    LazyColumn(
        modifier.fillMaxWidth().pointerInput(Unit) {
            // swipe right → previous month, left → next (INV-RF06.1)
            detectHorizontalDragGestures(onDragEnd = { if (drag > 120) vm.previous() else if (drag < -120) vm.next(); drag = 0f }) { _, d -> drag += d }
        },
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
    ) {
        items(st.reminders, key = { "r" + it.asset.id }) { r ->
            val name = if (r.asset.classe.isB3Listed) r.asset.codigo else r.asset.nome
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(tokens.infoBg).padding(12.dp)) {
                Text(stringResource(if (r.coupon) R.string.lembrete_cupom else R.string.lembrete_mensal, name, r.month.monthName()),
                    style = MaterialTheme.typography.bodyMedium, color = tokens.infoText)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onLaunchIncome(r) }) { Text(stringResource(R.string.lancar_provento)) }
                    TextButton(onClick = { vm.dismiss(r) }) { Text(stringResource(R.string.nao_pagou)) }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::previous, enabled = m.month > st.firstMonth) {
                    Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.rend_mes_anterior))
                }
                Text(m.month.monthYear(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = vm::next, enabled = !st.isCurrent) {
                    Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.rend_mes_seguinte), Modifier.rotate(180f))
                }
            }
        }
        item {
            HeroCard(Modifier.padding(top = 8.dp)) {
                val value = m.pct?.let { stringResource(R.string.rend_headline_pct, brlSigned(m.rendimento).nbsp(), formatPctSigned(it).nbsp()) } ?: brlSigned(m.rendimento).nbsp()
                Text(stringResource(R.string.rend_headline, m.month.monthName(), value), style = MaterialTheme.typography.headlineSmall.merge(TabularNumbers),
                    color = resultColor(m.rendimento), modifier = Modifier.semantics { heading() })
                if (st.isCurrent) st.lastSession?.let {
                    Text(stringResource(R.string.rend_ate_pregao, it.dayMonth()), style = MaterialTheme.typography.bodySmall, color = tokens.text2)
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = tokens.border)
                Tiles(listOf(
                    Stat(R.string.rend_valorizacao, brlSigned(m.valorizacao), color = resultColor(m.valorizacao)),
                    Stat(R.string.rend_proventos, brlSigned(m.proventos), color = resultColor(m.proventos)),
                ), boxed = false)
            }
        }
        item { YieldCharts(st) }
        if (m.assets.isEmpty()) item {
            Text(stringResource(R.string.rend_vazio_mes), Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(m.assets, key = { it.asset.id }) { y ->
            val a = y.asset
            Row(Modifier.fillMaxWidth().clickable { onOpenAsset(a.id) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AssetIcon(a.classe, 36)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(if (a.classe.isB3Listed || a.classe == AssetClass.CRIPTO) a.codigo else a.nome, style = MaterialTheme.typography.titleSmall)
                    Text(profileLine(a.declaredProfile, a.profileUserDefined) + if (y.parcial) " · " + stringResource(R.string.rend_parcial) else "",
                        style = MaterialTheme.typography.bodySmall, color = if (y.parcial) tokens.estimateText else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(brlSigned(y.yield.rendimento), style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers), color = resultColor(y.yield.rendimento))
                    Text(y.yield.pct?.let(::formatPctSigned) ?: "—", style = MaterialTheme.typography.bodySmall.merge(TabularNumbers), color = resultColor(y.yield.pct))
                }
            }
            HorizontalDivider()
        }
        // INV-BR-34: "Completar histórico" only by the user's tap
        if (m.parcial || vm.completion != null) item {
            Column(Modifier.padding(top = 16.dp)) {
                Text(stringResource(R.string.rend_parcial_explica), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.completar_explica), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
                OutlinedButton(onClick = vm::completeHistory, enabled = !vm.completing, modifier = Modifier.padding(top = 8.dp).actionButton()) {
                    Text(stringResource(if (vm.completing) R.string.completar_baixando else R.string.completar_historico))
                }
                vm.completion?.let { c ->
                    Text(
                        when (c) {
                            is DailyUpdate.Completion.Done -> if (c.months.isEmpty()) stringResource(R.string.completar_nada) else androidx.compose.ui.res.pluralStringResource(R.plurals.completar_ok, c.months.size, c.months.size)
                            DailyUpdate.Completion.NeedsUnmetered -> stringResource(R.string.completar_wifi)
                            DailyUpdate.Completion.Failed -> stringResource(R.string.completar_falhou)
                        },
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}


private val SHORT_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM/yy", PT_BR)
fun YearMonth.short(): String = format(SHORT_MONTH)

/** Signed monthly bars with their table; shared by Rendimentos and the asset detail. */
@Composable
fun MonthlyYieldChart(months: List<Pair<YearMonth, java.math.BigDecimal>>) {
    if (months.size < 2) return
    val maxM = months.maxBy { it.second }
    val minM = months.minBy { it.second }
    ChartFrame(
        stringResource(R.string.graf_rend_mes),
        stringResource(R.string.graf_resumo_barras, months.size, months.first().first.short(), months.last().first.short(),
            brlSigned(maxM.second), maxM.first.short(), brlSigned(minM.second), minM.first.short()),
        listOf(listOf("", stringResource(R.string.graf_rend_mes))) + months.map { (m, v) -> listOf(m.monthYear(), brlSigned(v)) },
    ) {
        BarChart(months.map { (m, v) -> Bar(m.short(), listOf(LocalTokens.current.up to v)) },
            tooltip = { i -> months[i].let { (m, v) -> m.monthYear() + " · " + brlSigned(v) } }, signed = true,
            valueLabel = if (months.size <= 6) ::brlSigned else { v -> brlSigned(v).substringBefore(',') })
    }
}

@Composable
private fun YieldCharts(st: YieldsState) {
    MonthlyYieldChart(st.history.map { it.month to it.rendimento })
    val inc = st.income
    if (inc.none { it.total.signum() > 0 }) return
    val assets = inc.first().byAsset.map { it.first }
    val names = assets.map { if (it.classe.isB3Listed) it.codigo else it.nome }
    val outros = stringResource(R.string.graf_outros)
    val colors = assets.indices.map { slotColor(it) }
    val other = LocalTokens.current.chartOther
    val best = inc.maxBy { it.total }
    val worst = inc.minBy { it.total }
    ChartFrame(
        stringResource(R.string.graf_proventos_mes),
        stringResource(R.string.graf_resumo_barras, inc.size, inc.first().month.short(), inc.last().month.short(),
            brl(best.total), best.month.short(), brl(worst.total), worst.month.short()),
        listOf(listOf("") + names + outros) + inc.map { im -> listOf(im.month.monthYear()) + im.byAsset.map { brl(it.second) } + brl(im.outros) },
    ) {
        BarChart(
            inc.map { im -> Bar(im.month.short(), im.byAsset.mapIndexed { i, p -> colors[i] to p.second } + (other to im.outros)) },
            tooltip = { i -> inc[i].let { im -> im.month.monthYear() + " · " + brl(im.total) + " · " +
                im.byAsset.filter { it.second.signum() > 0 }.joinToString(", ") { (a, v) -> (if (a.classe.isB3Listed) a.codigo else a.nome) + " " + brl(v) } } },
            signed = false,
        )
        Row(Modifier.fillMaxWidth()) {
            names.forEachIndexed { i, n -> Text("● ", color = colors[i], style = MaterialTheme.typography.bodySmall); Text("$n  ", style = MaterialTheme.typography.bodySmall) }
            if (inc.any { it.outros.signum() > 0 }) { Text("● ", color = other, style = MaterialTheme.typography.bodySmall); Text(outros, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
