package com.kodetech.investimentos.ui.ativos

import com.kodetech.investimentos.ui.common.brl
import com.kodetech.investimentos.ui.common.brlSigned
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.withStyle
import com.kodetech.investimentos.ui.charts.chartColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.ValuationMethod
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.domain.portfolio.AssetValuation
import com.kodetech.investimentos.domain.portfolio.isStale
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.ui.carteira.PortfolioState
import com.kodetech.investimentos.ui.carteira.changeColor
import com.kodetech.investimentos.ui.carteira.dayMonth
import com.kodetech.investimentos.ui.carteira.rateText
import com.kodetech.investimentos.ui.carteira.resultColor
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.icon
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.ui.shell.EmptyState
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers
import java.math.BigDecimal

enum class AssetSort(val label: Int) { VALOR(R.string.ord_valor), RESULTADO(R.string.ord_resultado), PREGAO(R.string.ord_pregao), NOME(R.string.ord_nome) }

/** INV-RF09.1 sort and filter, pure so it can be tested. */
fun sortAndFilter(vs: List<AssetValuation>, sort: AssetSort, classe: AssetClass?): List<AssetValuation> {
    val f = vs.filter { it.open && (classe == null || it.asset.classe == classe) }
    return when (sort) {
        AssetSort.VALOR -> f.sortedByDescending { it.valor }
        AssetSort.RESULTADO -> f.sortedByDescending { it.resultado }
        AssetSort.PREGAO -> f.sortedByDescending { it.session?.pct ?: BigDecimal(-1_000_000) }
        AssetSort.NOME -> f.sortedBy { it.asset.nome.lowercase() }
    }
}

@Composable
fun AssetsScreen(state: PortfolioState?, calendar: BusinessCalendar, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val st = state ?: run { com.kodetech.investimentos.ui.shell.Skeleton(modifier); return }
    if (st.open.isEmpty()) { EmptyState(modifier); return }
    var sort by rememberSaveable { mutableStateOf(AssetSort.VALOR) }
    var classe by rememberSaveable { mutableStateOf<AssetClass?>(null) }
    val classes = st.open.map { it.asset.classe }.distinct().sorted()
    val list = sortAndFilter(st.valuations, sort, classe)
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssetSort.entries.forEach { s -> FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(stringResource(s.label)) }) }
                }
                if (classes.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = classe == null, onClick = { classe = null }, label = { Text(stringResource(R.string.todas_classes)) })
                    classes.forEach { c -> FilterChip(selected = classe == c, onClick = { classe = c }, label = { Text(stringResource(c.label())) }) }
                }
            }
        }
        items(list, key = { it.asset.id }) { v ->
            AssetCard(v, st.today, calendar, Modifier.animateItem().clickable { onOpen(v.asset.id) })
        }
    }
}

@Composable
fun AssetCard(v: AssetValuation, today: java.time.LocalDate, calendar: BusinessCalendar, modifier: Modifier = Modifier) {
    val a = v.asset
    val t = LocalTokens.current
    // §12 font scale up to 200%: name and value no longer fit side by side, so the value goes below the name
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val name = if (a.classe.isB3Listed || a.classe == AssetClass.CRIPTO) a.codigo else a.nome
    val value = @Composable { Text(brl(v.valor), style = MaterialTheme.typography.titleSmall.merge(TabularNumbers)) }
    Row(
        // [modifier] (the tap) goes inside the rounded clip, so the ripple stays within the card
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).then(modifier)
            .border(1.dp, t.border, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        com.kodetech.investimentos.ui.common.AssetIcon(a.classe)
        // one idea per line, each using the full width: name and value; result and day change; details; status
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (stacked) { Text(name, style = MaterialTheme.typography.titleSmall); value() }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                value()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(brlSigned(v.resultado) + (v.resultadoPct?.let { " · " + formatPctSigned(it) } ?: ""), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall.merge(TabularNumbers), color = resultColor(v.resultado))
                v.session?.let { s ->
                    val c = changeColor(s.pct)
                    Text(formatPctSigned(s.pct), style = MaterialTheme.typography.labelMedium.merge(TabularNumbers), color = c,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
            Text(stringResource(a.classe.label()) + (rateText(a)?.let { " · $it" } ?: "") + (a.vencimento?.let { " · " + stringResource(R.string.vence_em, it.br()) } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = t.text2)
            // INV-RF06.3 income profile, then freshness (warnings keep their color)
            val fresh = freshness(v, today, calendar)
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append(profileLine(a.declaredProfile, a.profileUserDefined))
                    fresh?.let { (text, warn) ->
                        append(" · ")
                        if (warn) withStyle(androidx.compose.ui.text.SpanStyle(color = t.estimateText)) { append(text) } else append(text)
                    }
                },
                style = MaterialTheme.typography.bodySmall, color = t.text2,
            )
        }
    }
}

@Composable
fun profileLine(p: IncomeProfile, userDefined: Boolean): String {
    val base = stringResource(p.label())
    return if (userDefined) stringResource(R.string.perfil_definido_por_voce, base) else base
}

/** Freshness: session date, "sem cotação", "estimado", "ajustado em", "cotação desatualizada". */
@Composable
private fun freshness(v: AssetValuation, today: java.time.LocalDate, calendar: BusinessCalendar): Pair<String, Boolean>? {
    val precoData = v.precoData
    return when {
        v.asset.method == ValuationMethod.MARKET_QUOTE && precoData == null -> stringResource(R.string.sem_cotacao) to true
        v.asset.method == ValuationMethod.MARKET_QUOTE && v.asset.classe != AssetClass.CRIPTO && precoData != null && isStale(precoData, today, calendar) ->
            stringResource(R.string.cot_desatualizada) + " · " + precoData.br() to true
        v.session != null -> stringResource(R.string.ultimo_pregao, v.session!!.date.dayMonth()) to false
        v.ajustadoEm != null -> stringResource(R.string.ajustado_em, v.ajustadoEm!!.br()) to false
        v.asset.method != ValuationMethod.MARKET_QUOTE && v.asset.method != ValuationMethod.MANUAL -> stringResource(R.string.estimado) to v.estimado
        else -> null
    }
}
