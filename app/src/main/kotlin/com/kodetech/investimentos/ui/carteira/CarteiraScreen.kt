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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material3.Icon
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.onSizeChanged

/** The parts of Carteira the user can put in any order (lápis in the top bar). */
enum class CarteiraSection(val title: Int) {
    RESUMO(R.string.secao_resumo),
    INDICADORES(R.string.secao_indicadores),
    EVOLUCAO(R.string.graf_evolucao),
    ALOCACAO_TIPO(R.string.cart_alocacao_tipo),
    ALOCACAO_CLASSE(R.string.cart_alocacao_classe),
}

/** The saved order, with unknown names dropped and sections added by a newer version appended in their default place. */
fun carteiraOrder(saved: List<String>): List<CarteiraSection> {
    val known = saved.mapNotNull { n -> CarteiraSection.entries.firstOrNull { it.name == n } }.distinct()
    return known + (CarteiraSection.entries - known.toSet())
}

/**
 * §10.8 / INV-BR-45: headline, month yield line, indicators, evolution, allocation, in the user's [order].
 * The reminders stay on top. [organizing]: the sections become a list to drag into a new order.
 */
@Composable
fun CarteiraScreen(
    state: PortfolioState?,
    modifier: Modifier = Modifier,
    backupReminder: Boolean = false,
    onBackup: () -> Unit = {},
    onLater: () -> Unit = {},
    order: List<CarteiraSection> = CarteiraSection.entries,
    organizing: Boolean = false,
    onOrder: (List<CarteiraSection>) -> Unit = {},
) {
    val st = state ?: run { com.kodetech.investimentos.ui.shell.Skeleton(modifier); return }
    if (st.open.isEmpty()) { EmptyState(modifier); return }
    val s = st.summary
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (organizing) {
            SectionOrganizer(order, onOrder)
            return@Column
        }
        if (backupReminder) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(8.dp)).background(LocalTokens.current.infoBg).padding(12.dp)) {
                Text(stringResource(R.string.bk_lembrete), style = MaterialTheme.typography.bodyMedium, color = LocalTokens.current.infoText)
                Row {
                    androidx.compose.material3.TextButton(onClick = onBackup) { Text(stringResource(R.string.bk_fazer)) }
                    androidx.compose.material3.TextButton(onClick = onLater) { Text(stringResource(R.string.bk_agora_nao)) }
                }
            }
        }
        if (s.bolsaNegativa) {
            Text(
                stringResource(R.string.cart_bolsa_lembrete),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalTokens.current.infoText,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(8.dp)).background(LocalTokens.current.infoBg).padding(12.dp),
            )
        }
        order.forEachIndexed { i, section ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            when (section) {
                CarteiraSection.RESUMO -> Resumo(s)
                CarteiraSection.INDICADORES -> Indicadores(s)
                CarteiraSection.EVOLUCAO -> EvolutionChart(st)
                CarteiraSection.ALOCACAO_TIPO -> AlocacaoTipo(st)
                CarteiraSection.ALOCACAO_CLASSE -> AlocacaoClasse(st)
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

/** INV-BR-45 headline and line, in a highlight card with the two totals behind them. */
@Composable
private fun Resumo(s: com.kodetech.investimentos.domain.portfolio.PortfolioSummary) {
    val t = LocalTokens.current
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
}

@Composable
private fun Indicadores(s: com.kodetech.investimentos.domain.portfolio.PortfolioSummary) {
    Column {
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
    }
}

private fun PortfolioState.valueByClass() =
    open.groupBy { it.asset.classe }.mapValues { (_, vs) -> vs.fold(BigDecimal.ZERO) { a, v -> a + v.valor } }

@Composable
private fun SectionTitle(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp).semantics { heading() })
}

/** By kind of investment: the class shares added up per group, largest first. */
@Composable
private fun AlocacaoTipo(st: PortfolioState) {
    val s = st.summary
    if (s.alocacao.isEmpty()) return
    val byClass = st.valueByClass()
    val groups = s.alocacao.groupBy { it.first.group }
        .map { (g, cs) -> Triple(g, cs.fold(BigDecimal.ZERO) { a, c -> a + c.second }, cs.fold(BigDecimal.ZERO) { a, c -> a + (byClass[c.first] ?: BigDecimal.ZERO) }) }
        .sortedByDescending { it.second }
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(R.string.cart_alocacao_tipo)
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
    }
}

@Composable
private fun AlocacaoClasse(st: PortfolioState) {
    val s = st.summary
    if (s.alocacao.isEmpty()) return
    val byClass = st.valueByClass()
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(R.string.cart_alocacao_classe)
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
}

/**
 * The sections as a list to drag up or down by their handle. Each move is saved when the finger lifts;
 * TalkBack offers "Mover para cima" / "Mover para baixo" on each row.
 */
@Composable
private fun SectionOrganizer(order: List<CarteiraSection>, onOrder: (List<CarteiraSection>) -> Unit) {
    val t = LocalTokens.current
    // one state for the whole session: the drag handlers below are created once and must keep seeing the same list
    var items by remember { mutableStateOf(order) }
    var dragging by remember { mutableStateOf<CarteiraSection?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(order) { if (dragging == null) items = order }
    val save by rememberUpdatedState(onOrder)
    // measured, not fixed: at a large font a title wraps and the row grows
    val heights = remember { mutableStateMapOf<CarteiraSection, Int>() }
    val gap = 8.dp
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val up = stringResource(R.string.org_subir)
    val down = stringResource(R.string.org_descer)
    fun move(from: Int, to: Int) {
        if (to !in items.indices || to == from) return
        items = items.toMutableList().apply { add(to, removeAt(from)) }
    }
    Text(stringResource(R.string.org_dica), style = MaterialTheme.typography.bodyMedium, color = t.text2, modifier = Modifier.padding(bottom = 12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        items.forEach { section ->
            key(section) {
                val lifted = dragging == section
                val elevation by animateDpAsState(if (lifted) 8.dp else 0.dp, label = "lift")
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .onSizeChanged { heights[section] = it.height }
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) offset else 0f }
                        .shadow(elevation, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (lifted) t.surface else t.surface2)
                        .border(1.dp, t.border, RoundedCornerShape(12.dp))
                        .pointerInput(section) {
                            detectDragGestures(
                                onDragStart = { dragging = section; offset = 0f },
                                onDragEnd = { dragging = null; offset = 0f; save(items) },
                                onDragCancel = { dragging = null; offset = 0f; save(items) },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                // past half of the neighbour, swap; the row's new place absorbs that distance
                                while (true) {
                                    val i = items.indexOf(section)
                                    val next = if (offset > 0) i + 1 else i - 1
                                    if (next !in items.indices) break
                                    val span = (heights[items[next]] ?: 0) + gapPx
                                    if (kotlin.math.abs(offset) <= span / 2) break
                                    move(i, next)
                                    offset -= if (offset > 0) span else -span
                                }
                            }
                        }
                        .semantics(mergeDescendants = true) {
                            customActions = listOf(
                                CustomAccessibilityAction(up) { val i = items.indexOf(section); move(i, i - 1); onOrder(items); true },
                                CustomAccessibilityAction(down) { val i = items.indexOf(section); move(i, i + 1); onOrder(items); true },
                            )
                        }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_grip_vertical), contentDescription = null, tint = t.text2)
                    Text(stringResource(section.title), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    if (items != CarteiraSection.entries) {
        androidx.compose.material3.TextButton(onClick = { items = CarteiraSection.entries; onOrder(items) }, Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.org_padrao))
        }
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
