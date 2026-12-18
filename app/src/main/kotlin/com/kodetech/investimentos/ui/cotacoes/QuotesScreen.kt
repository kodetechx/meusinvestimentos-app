package com.kodetech.investimentos.ui.cotacoes

import com.kodetech.investimentos.ui.common.actionButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.market.FetchStatus
import com.kodetech.investimentos.data.market.Source
import com.kodetech.investimentos.domain.money.formatBrl
import com.kodetech.investimentos.domain.money.formatPct
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers

@Composable
fun QuotesScreen(vm: QuotesViewModel, modifier: Modifier = Modifier) {
    val s by vm.state.collectAsStateWithLifecycle()
    val st = s ?: run { com.kodetech.investimentos.ui.shell.Skeleton(modifier); return }
    val tokens = LocalTokens.current
    if (!st.holdsAnything) {
        Text(stringResource(R.string.cot_vazio), modifier.padding(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
        item {
            val done = vm.lastReport?.allDone == true
            OutlinedButton(onClick = vm::refresh, enabled = !vm.updating, modifier = Modifier.actionButton()) {
                Text(stringResource(when { vm.updating -> R.string.cot_atualizando; done -> R.string.cot_ja_atualizado; else -> R.string.cot_atualizar }))
            }
        }
        if (st.quotes.isNotEmpty()) {
            item { Header(R.string.cot_seus_ativos) }
            items(st.quotes, key = { it.asset.id }) { q ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(q.asset.codigo, style = MaterialTheme.typography.titleSmall)
                        val sub = when {
                            q.close == null -> stringResource(R.string.cot_sem_cotacao)
                            q.stale -> stringResource(R.string.cot_desatualizada) + " · " + q.date!!.br()
                            else -> stringResource(R.string.cot_em, q.date!!.br())
                        }
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = if (q.stale) tokens.estimateText else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(q.close?.let(::formatBrl) ?: "—", style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers))
                        q.changePct?.let { c ->
                            Text(
                                formatPctSigned(c),
                                style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                                color = when (c.signum()) { 1 -> tokens.up; -1 -> tokens.down; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                            )
                        }
                    }
                }
                HorizontalDivider()
            }
        }
        if (st.indicators.isNotEmpty()) {
            item { Header(R.string.cot_indicadores) }
            items(st.indicators, key = { it.kind }) { i ->
                val (label, value) = when (i.kind) {
                    IndicatorKind.CDI -> R.string.ind_cdi to stringResource(R.string.ind_aa, formatPct(i.value))
                    IndicatorKind.SELIC -> R.string.ind_selic to stringResource(R.string.ind_aa, formatPct(i.value))
                    IndicatorKind.IPCA_12M -> R.string.ind_ipca to formatPct(i.value)
                    IndicatorKind.POUPANCA -> R.string.ind_poupanca to formatPct(i.value)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.cot_em, i.date.br()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(value, style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers))
                }
                HorizontalDivider()
            }
        }
        // INV-BR-43: each source with its own status and date; one failing never blocks the others
        val waitingWifi = vm.lastReport?.sources?.get(Source.CVM)?.waitingWifi == true
        if (st.sources.isNotEmpty() || waitingWifi) {
            item { Header(R.string.cot_fontes) }
            items(st.sources, key = { it.source }) { l ->
                val src = runCatching { Source.valueOf(l.source) }.getOrNull() ?: return@items
                val status = runCatching { FetchStatus.valueOf(l.status) }.getOrNull() ?: return@items
                Text(
                    stringResource(sourceLabel(src)) + " · " + stringResource(statusLabel(status)) + " · " + l.refDate.br(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == FetchStatus.ERROR) tokens.dangerText else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            if (waitingWifi) item {
                Text(stringResource(R.string.cot_aguardando_wifi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Header(res: Int) = Text(
    stringResource(res),
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() },
)

private fun sourceLabel(s: Source) = when (s) {
    Source.B3 -> R.string.fonte_B3; Source.BCB -> R.string.fonte_BCB; Source.CVM -> R.string.fonte_CVM; Source.MB -> R.string.fonte_MB
}

private fun statusLabel(s: FetchStatus) = when (s) {
    FetchStatus.OK -> R.string.st_OK; FetchStatus.NO_SESSION -> R.string.st_NO_SESSION
    FetchStatus.NOT_PUBLISHED -> R.string.st_NOT_PUBLISHED; FetchStatus.ERROR -> R.string.st_ERROR
}

