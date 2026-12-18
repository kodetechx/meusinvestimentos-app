package com.kodetech.investimentos.ui.ativos

import com.kodetech.investimentos.ui.common.actionButton
import com.kodetech.investimentos.ui.common.ButtonHeight
import com.kodetech.investimentos.ui.common.brl
import com.kodetech.investimentos.ui.common.brlAxis
import com.kodetech.investimentos.ui.common.brlSigned
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.ValuationMethod
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.chronological
import com.kodetech.investimentos.domain.money.formatDecimalInput
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.domain.money.formatQuantity
import com.kodetech.investimentos.domain.money.parseDecimalBr
import com.kodetech.investimentos.domain.portfolio.PriceMove
import com.kodetech.investimentos.domain.portfolio.monthYield
import com.kodetech.investimentos.ui.rendimentos.monthYear
import com.kodetech.investimentos.ui.rendimentos.MonthlyYieldChart
import com.kodetech.investimentos.ui.charts.ChartFrame
import com.kodetech.investimentos.ui.charts.LineChart
import com.kodetech.investimentos.ui.charts.LineSeries
import com.kodetech.investimentos.domain.portfolio.AssetValuation
import com.kodetech.investimentos.domain.yield.missingFiiIncome
import com.kodetech.investimentos.domain.yield.observeIncome
import com.kodetech.investimentos.ui.carteira.PortfolioState
import com.kodetech.investimentos.ui.carteira.changeColor
import com.kodetech.investimentos.ui.carteira.dayMonth
import com.kodetech.investimentos.ui.carteira.rateText
import com.kodetech.investimentos.ui.carteira.resultColor
import com.kodetech.investimentos.ui.common.Choice
import com.kodetech.investimentos.ui.common.DateInput
import com.kodetech.investimentos.ui.common.Input
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers

/** INV-RF09.3. Charts and the monthly-yield table arrive in P5/P6. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetDetailScreen(
    state: PortfolioState?,
    assetId: String,
    onBack: () -> Unit,
    onNewEntry: (assetId: String, tipo: EntryType?) -> Unit,
    onEditEntry: (entryId: String) -> Unit,
    onSaveAsset: (Asset) -> Unit,
) {
    val st = state ?: return
    val v = st.valuations.firstOrNull { it.asset.id == assetId } ?: run { onBack(); return }
    val a = v.asset
    val entries = st.entriesByAsset[assetId].orEmpty()
    var editing by remember { mutableStateOf(false) }
    val tokens = LocalTokens.current

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (a.classe.isB3Listed || a.classe == AssetClass.CRIPTO) a.codigo else a.nome, maxLines = 1) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.voltar)) } },
        )
    }) { p ->
        Column(Modifier.padding(p).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            com.kodetech.investimentos.ui.common.HeroCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.kodetech.investimentos.ui.common.AssetIcon(a.classe, 32)
                    Text(stringResource(a.classe.label()) + (rateText(a)?.let { " · $it" } ?: ""), Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = tokens.text2)
                }
                Text(brl(v.valor), style = MaterialTheme.typography.headlineSmall.merge(TabularNumbers), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
                Text(brlSigned(v.resultado) + (v.resultadoPct?.let { " (" + formatPctSigned(it) + ")" } ?: ""),
                    style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers), color = resultColor(v.resultado))
            }

            // notices
            val notices = buildList {
                if (v.session?.suspicious == true) add(stringResource(R.string.det_salto) to EntryType.EVENTO)
                if (a.classe == AssetClass.TESOURO) add(stringResource(R.string.det_tesouro_curva) to null)
                if (a.method == ValuationMethod.INDEXER_CURVE || a.method == ValuationMethod.SAVINGS_RULE || a.method == ValuationMethod.CVM_QUOTA)
                    add(stringResource(R.string.det_bruto) to null)
                if (a.method == ValuationMethod.MANUAL) {
                    val last = entries.maxOf { it.data }
                    if (last.isBefore(st.today.minusDays(30))) add(stringResource(R.string.det_manual_antigo, a.nome, last.br()) to EntryType.AJUSTE_SALDO)
                }
                if (a.classe == AssetClass.FII && missingFiiIncome(entries, st.today)) add(stringResource(R.string.det_sem_rend_fii) to EntryType.PROVENTO)
            }
            notices.forEach { (text, action) ->
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tokens.infoBg).padding(12.dp)) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = tokens.infoText)
                    if (action == EntryType.EVENTO) TextButton(onClick = { onNewEntry(a.id, EntryType.EVENTO) }) { Text(stringResource(R.string.det_registrar_evento)) }
                    if (action == EntryType.AJUSTE_SALDO) TextButton(onClick = { onNewEntry(a.id, EntryType.AJUSTE_SALDO) }) { Text(stringResource(R.string.det_ajustar_saldo)) }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onNewEntry(a.id, null) }, Modifier.weight(1f).heightIn(min = ButtonHeight)) { Text(stringResource(R.string.det_novo_lancamento), maxLines = 1) }
                OutlinedButton(onClick = { editing = true }, Modifier.weight(1f).heightIn(min = ButtonHeight)) { Text(stringResource(R.string.det_editar_ativo), maxLines = 1) }
            }
            if (a.method != ValuationMethod.MARKET_QUOTE && a.method != ValuationMethod.CVM_QUOTA) {
                OutlinedButton(onClick = { onNewEntry(a.id, EntryType.AJUSTE_SALDO) }, Modifier.padding(top = 8.dp).actionButton()) { Text(stringResource(R.string.det_ajustar_saldo)) }
            }

            // INV-BR-36 price movement
            if (a.method == ValuationMethod.MARKET_QUOTE) {
                Header(R.string.det_movimento)
                v.session?.let { s -> Move(stringResource(R.string.ultimo_pregao, s.date.dayMonth()), PriceMove(s.value, s.pct), isTotal = true) }
                st.valuator.monthMove(a, st.today)?.let { Move(stringResource(R.string.det_no_mes), it) }
                st.valuator.sincePurchase(v)?.let { Move(stringResource(R.string.det_desde_compra), it) }
            }

            Header(R.string.det_posicao)
            v.qtd?.let { Fact(R.string.det_quantidade, formatQuantity(it)) }
            v.precoMedio?.let { Fact(R.string.det_preco_medio, brl(it)) }
            v.preco?.let { Fact(R.string.det_preco_atual, brl(it) + (v.precoData?.let { d -> " · " + d.br() } ?: " · " + stringResource(R.string.sem_cotacao))) }
            Fact(R.string.det_custo, brl(v.custo))
            Fact(R.string.det_valor_atual, brl(v.valor) + if (v.estimado) " · " + stringResource(R.string.estimado) else "")
            if (v.proventos.signum() != 0) Fact(R.string.det_proventos, brl(v.proventos))
            if (v.realizado.signum() != 0) Fact(R.string.det_realizado, brlSigned(v.realizado))

            // §10.10 Cotação: closes with the average purchase price as a dashed reference
            if (a.method == ValuationMethod.MARKET_QUOTE) PriceChart(st, v)

            // INV-RF06.2: the last 12 months (chart oldest first, table newest first)
            val current = java.time.YearMonth.from(st.today)
            val firstMonth = java.time.YearMonth.from(entries.minOf { it.data })
            val yields = (0L until 12L).map { current.minusMonths(it) }.filter { it >= firstMonth }.map { st.valuator.monthYield(a, entries, it, st.today) }
            MonthlyYieldChart(yields.reversed().map { it.month to it.yield.rendimento })
            Header(R.string.det_rendimentos)
            yields.forEach { y ->
                val m = y.month
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(m.monthYear() + if (y.parcial) " · " + stringResource(R.string.rend_parcial) else "", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = if (y.parcial) tokens.estimateText else MaterialTheme.colorScheme.onSurface)
                    Text(brlSigned(y.yield.rendimento) + (y.yield.pct?.let { " · " + formatPctSigned(it) } ?: ""),
                        style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers), color = resultColor(y.yield.rendimento))
                }
                HorizontalDivider()
            }

            // INV-RF06.3 declared and observed income profile
            Text(stringResource(R.string.det_rende, profileLine(a.declaredProfile, a.profileUserDefined)), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp))
            if (a.method == ValuationMethod.MARKET_QUOTE) {
                val obs = observeIncome(entries, st.today)
                val observed = obs.profile
                if (observed != null && observed != a.declaredProfile) {
                    Text(stringResource(R.string.det_observado, stringResource(observed.label()), obs.monthsWithIncome),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Header(R.string.det_lancamentos)
            entries.chronological().reversed().forEach { e -> EntryLine(a, e) { onEditEntry(e.id) } }
            Spacer(Modifier.height(80.dp))
        }
    }
    if (editing) EditAssetDialog(a, onDismiss = { editing = false }, onSave = { onSaveAsset(it); editing = false })
}

@Composable
private fun Header(res: Int) = Text(stringResource(res), style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(top = 24.dp, bottom = 4.dp).semantics { heading() })

@Composable
private fun Fact(label: Int, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
    }
    HorizontalDivider()
}

/** [isTotal]: the session move is in R$ for the position; the others per unit. */
@Composable
private fun Move(label: String, m: PriceMove, isTotal: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(brlSigned(m.value) + " (" + formatPctSigned(m.pct) + ")", style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers),
            color = if (isTotal) changeColor(m.pct) else resultColor(m.pct))
    }
    HorizontalDivider()
}

@Composable
private fun EntryLine(a: Asset, e: Entry, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(e.tipo.label(a.classe)), style = MaterialTheme.typography.bodyMedium)
            Text(e.data.br() + (e.quantidade?.let { " · " + formatQuantity(it) } ?: ""), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (e.tipo != EntryType.EVENTO) Text(brl(e.valor), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
    }
    HorizontalDivider()
}

/** "Editar ativo": name, rate, maturity, declared profile (class and code identify the asset and stay). */
@Composable
private fun EditAssetDialog(a: Asset, onDismiss: () -> Unit, onSave: (Asset) -> Unit) {
    var nome by remember { mutableStateOf(a.nome) }
    var taxa by remember { mutableStateOf(a.taxa?.let(::formatDecimalInput).orEmpty()) }
    var vencimento by remember { mutableStateOf(a.vencimento) }
    var perfil by remember { mutableStateOf(a.profileOverride) }
    val taxaValue = parseDecimalBr(taxa)
    val taxaOk = a.indexador == null || taxa.isBlank() || (taxaValue != null && taxaValue.signum() >= 0)
    val padrao = stringResource(R.string.perfil_padrao, stringResource(a.classe.defaultProfile(a.cupom).label()))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.det_editar_ativo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Input(nome, { nome = it }, R.string.campo_nome)
                if (a.indexador != null) Input(taxa, { taxa = it }, when (a.indexador) {
                    com.kodetech.investimentos.domain.assets.Indexador.CDI -> R.string.campo_taxa_cdi
                    com.kodetech.investimentos.domain.assets.Indexador.SELIC -> R.string.campo_taxa_selic
                    com.kodetech.investimentos.domain.assets.Indexador.IPCA -> R.string.campo_taxa_ipca
                    else -> R.string.campo_taxa_pre
                }, decimal = true,
                    error = if (taxaOk) null else stringResource(R.string.erro_numero))
                if (a.vencimento != null) DateInput(R.string.campo_vencimento, vencimento, { vencimento = it }, max = null)
                // index −1 = class default (Choice treats null as "nothing selected")
                Choice(R.string.campo_perfil_declarado, listOf(-1) + IncomeProfile.entries.indices, perfil?.ordinal ?: -1,
                    text = { i -> if (i < 0) padrao else stringResource(IncomeProfile.entries[i].label()) },
                    onSelect = { i -> perfil = IncomeProfile.entries.getOrNull(i) })
            }
        },
        confirmButton = {
            TextButton(enabled = nome.isNotBlank() && taxaOk, onClick = {
                onSave(a.copy(nome = nome.trim(), taxa = if (a.indexador == null) a.taxa else taxaValue, vencimento = vencimento, profileOverride = perfil))
            }) { Text(stringResource(R.string.salvar)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancelar)) } },
    )
}


@Composable
private fun PriceChart(st: PortfolioState, v: AssetValuation) {
    val closes = v.asset.quoteSymbol?.let { st.valuator.closes(it) }.orEmpty()
    if (closes.size < 2) return
    val pm = v.precoMedio
    val fech = stringResource(R.string.graf_fechamento)
    val medio = stringResource(R.string.graf_preco_medio)
    ChartFrame(
        stringResource(R.string.graf_cotacao),
        stringResource(R.string.graf_resumo_cotacao, closes.first().first.br(), closes.last().first.br(), brl(closes.last().second), pm?.let(::brl) ?: "—"),
        listOf(listOf("", fech)) + closes.map { (d, c) -> listOf(d.br(), brl(c)) },
    ) {
        LineChart(
            listOfNotNull(
                LineSeries(fech, LocalTokens.current.chart1, closes.map { it.second }),
                pm?.let { LineSeries(medio, MaterialTheme.colorScheme.onSurfaceVariant, closes.map { _ -> it }, dashed = true) },
            ),
            tooltip = { i -> closes[i].let { (d, c) -> d.br() + " · " + brl(c) } },
            endLabel = ::brl,
            axisLabel = ::brlAxis,
            xLabels = closes.first().first.br() to closes.last().first.br(),
        )
    }
}
