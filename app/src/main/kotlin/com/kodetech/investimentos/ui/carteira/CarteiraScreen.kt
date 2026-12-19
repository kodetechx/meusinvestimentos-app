package com.kodetech.investimentos.ui.carteira

import androidx.compose.foundation.layout.FlowRow
import com.kodetech.investimentos.ui.common.brl
import com.kodetech.investimentos.ui.common.brlAxis
import com.kodetech.investimentos.ui.common.HeroCard
import com.kodetech.investimentos.ui.common.nbsp
import com.kodetech.investimentos.ui.common.Stat
import com.kodetech.investimentos.ui.common.Tiles
import com.kodetech.investimentos.ui.common.brlSigned
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.kodetech.investimentos.domain.portfolio.EvolutionPoint
import com.kodetech.investimentos.domain.portfolio.EvolutionRange
import com.kodetech.investimentos.domain.portfolio.evolution
import com.kodetech.investimentos.ui.charts.ChartFrame
import com.kodetech.investimentos.ui.charts.LineChart
import com.kodetech.investimentos.ui.charts.LineSeries
import com.kodetech.investimentos.ui.charts.chartColor
import com.kodetech.investimentos.ui.charts.DonutChart
import com.kodetech.investimentos.domain.assets.group
import com.kodetech.investimentos.ui.common.br
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.money.formatPct
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.ui.shell.EmptyState
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers
import java.math.BigDecimal

/** §10.8 / INV-BR-45: headline, month yield line, indicators, allocation. Charts arrive in P6. */
@Composable
fun CarteiraScreen(state: PortfolioState?, modifier: Modifier = Modifier, backupReminder: Boolean = false, onBackup: () -> Unit = {}, onLater: () -> Unit = {}) {
    val st = state ?: run { com.kodetech.investimentos.ui.shell.Skeleton(modifier); return }
    if (st.open.isEmpty()) { EmptyState(modifier); return }
    val s = st.summary
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        val t = LocalTokens.current
        // INV-BR-45 headline and line, in a highlight card with the two totals behind them
        HeroCard {
            Text(
                stringResource(R.string.cart_headline, brl(s.patrimonio).nbsp()),
                style = MaterialTheme.typography.headlineSmall.merge(TabularNumbers),
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(4.dp))
            val line = if (s.resultado.signum() < 0) stringResource(R.string.cart_abaixo, brl(s.resultado.negate()).nbsp())
            else stringResource(R.string.cart_rendeu, brlSigned(s.rendeuNoMes).nbsp())
            Text(line, style = MaterialTheme.typography.bodyLarge, color = resultColor(if (s.resultado.signum() < 0) s.resultado else s.rendeuNoMes))
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = t.border)
            Pair(
                Stat(R.string.ind_investido, brl(s.investido)),
                Stat(R.string.ind_resultado, brlSigned(s.resultado), s.resultadoPct?.let(::formatPctSigned), resultColor(s.resultado)),
            ).let { (l, r) -> Tiles(listOf(l, r), boxed = false) }
        }
        if (backupReminder) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(LocalTokens.current.infoBg).padding(12.dp)) {
                Text(stringResource(R.string.bk_lembrete), style = MaterialTheme.typography.bodyMedium, color = LocalTokens.current.infoText)
                androidx.compose.foundation.layout.Row {
                    androidx.compose.material3.TextButton(onClick = onBackup) { Text(stringResource(R.string.bk_fazer)) }
                    androidx.compose.material3.TextButton(onClick = onLater) { Text(stringResource(R.string.bk_agora_nao)) }
                }
            }
        }
        if (s.bolsaNegativa) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.cart_bolsa_lembrete),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalTokens.current.infoText,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(LocalTokens.current.infoBg).padding(12.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Tiles(listOfNotNull(
            Stat(R.string.ind_rendeu_mes, brlSigned(s.rendeuNoMes), s.rendeuNoMesPct?.let(::formatPctSigned), resultColor(s.rendeuNoMes)),
            s.bolsaValor?.let { v -> s.bolsaData?.let { d ->
                Stat(R.string.ind_bolsa, brlSigned(v), s.bolsaPct?.let(::formatPctSigned), changeColor(v), arg = d.dayMonth())
            } },
            Stat(R.string.ind_proventos_mes, brl(s.proventosMes)),
            Stat(R.string.ind_proventos_12m, brl(s.proventos12m)),
        ), boxed = true)
        if (s.estimado) {
            Text(stringResource(R.string.estimado_bruto), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        EvolutionChart(st)
        if (s.alocacao.isNotEmpty()) {
            Text(stringResource(R.string.cart_alocacao), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() })
            val byClass = st.open.groupBy { it.asset.classe }.mapValues { (_, vs) -> vs.fold(BigDecimal.ZERO) { a, v -> a + v.valor } }
            // by kind of investment: the class shares added up per group, largest first
            val groups = s.alocacao.groupBy { it.first.group }
                .map { (g, cs) -> Triple(g, cs.fold(BigDecimal.ZERO) { a, c -> a + c.second }, cs.fold(BigDecimal.ZERO) { a, c -> a + (byClass[c.first] ?: BigDecimal.ZERO) }) }
                .sortedByDescending { it.second }
            Text(stringResource(R.string.cart_por_tipo), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
            val top = groups.first()
            DonutChart(
                groups.map { (g, pct, _) -> g.chartColor() to pct.toFloat() / 100f }, // drawing only, never money
                groups.map { (g, pct, _) -> stringResource(g.label()) + " " + formatPct(pct) }.joinToString(", "),
                formatPct(top.second), stringResource(top.first.label()),
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
            )
            groups.forEach { (g, pct, valor) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(g.chartColor()))
                    Text(stringResource(g.label()), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    Text(formatPct(pct) + "  " + brl(valor), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
                }
            }
            Text(stringResource(R.string.cart_por_classe), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            AllocationBar(s.alocacao)
            // §11.3: the class list with % and R$ is always beside the bar (no color-only reading)
            s.alocacao.forEach { (c, pct) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(c.chartColor()))
                    Text(stringResource(c.label()), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    Text(formatPct(pct) + "  " + brl(byClass[c] ?: BigDecimal.ZERO), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}


@Composable
private fun AllocationBar(parts: List<Pair<AssetClass, BigDecimal>>) {
    val desc = parts.map { (c, p) -> stringResource(c.label()) + " " + formatPct(p) }.joinToString(", ")
    Row(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).semantics { contentDescription = desc }) {
        parts.forEachIndexed { i, (_, pct) ->
            val w = pct.toFloat() / 100f // layout weight only, never money
            if (w > 0f) Box(Modifier.weight(w).fillMaxHeight().background(parts[i].first.chartColor()))
        }
    }
}

@Composable
private fun EvolutionChart(st: PortfolioState) {
    var range by rememberSaveable { mutableStateOf(EvolutionRange.M6) }
    val points by produceState<List<EvolutionPoint>>(emptyList(), st, range) {
        value = withContext(Dispatchers.Default) {
            st.valuator.evolution(st.valuations.map { it.asset }, st.entriesByAsset, range, st.today)
        }
    }
    if (points.size < 2) return
    val pat = stringResource(R.string.graf_patrimonio)
    val inv = stringResource(R.string.graf_investido)
    val first = points.first()
    val last = points.last()
    ChartFrame(
        stringResource(R.string.graf_evolucao),
        stringResource(R.string.graf_resumo_evolucao, first.date.br(), last.date.br(), brl(first.patrimonio), brl(last.patrimonio), brl(last.investido)),
        listOf(listOf("", pat, inv)) + points.map { listOf(it.date.br(), brl(it.patrimonio), brl(it.investido)) },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(EvolutionRange.M1 to R.string.graf_1m, EvolutionRange.M6 to R.string.graf_6m, EvolutionRange.A1 to R.string.graf_1a, EvolutionRange.TUDO to R.string.graf_tudo)
                .forEach { (r, l) -> FilterChip(selected = range == r, onClick = { range = r }, label = { Text(stringResource(l)) }) }
        }
        LineChart(
            listOf(
                LineSeries(pat, LocalTokens.current.chart1, points.map { it.patrimonio }),
                LineSeries(inv, MaterialTheme.colorScheme.onSurfaceVariant, points.map { it.investido }, dashed = true),
            ),
            tooltip = { i -> points[i].let { p -> p.date.br() + " · " + pat + " " + brl(p.patrimonio) + " · " + inv + " " + brl(p.investido) } },
            endLabel = ::brl,
            axisLabel = ::brlAxis,
            xLabels = first.date.br() to last.date.br(),
        )
    }
}
