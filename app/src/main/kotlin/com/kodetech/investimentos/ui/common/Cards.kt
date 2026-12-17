package com.kodetech.investimentos.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.ui.charts.chartColor
import com.kodetech.investimentos.ui.icon
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers

/** The highlighted block at the top of a screen (Carteira, Rendimentos, asset detail). */
@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalTokens.current.surface2).padding(16.dp), content = content)

/** One labelled figure; [arg] fills a "%1$s" in the label. */
data class Stat(val label: Int, val value: String, val extra: String? = null, val color: Color? = null, val arg: String? = null)

/** Figures two per row (one per row at large font sizes); [boxed] draws each in its own bordered tile. */
@Composable
fun Tiles(stats: List<Stat>, boxed: Boolean) {
    val t = LocalTokens.current
    val perRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { st ->
                    val box = if (boxed) Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, t.border, RoundedCornerShape(12.dp)).padding(12.dp) else Modifier
                    Column(Modifier.weight(1f).fillMaxHeight().then(box).semantics(mergeDescendants = true) {}) {
                        Text(if (st.arg != null) stringResource(st.label, st.arg) else stringResource(st.label), style = MaterialTheme.typography.bodySmall, color = t.text2)
                        Text(st.value, style = MaterialTheme.typography.titleMedium.merge(TabularNumbers), color = st.color ?: MaterialTheme.colorScheme.onSurface)
                        st.extra?.let { Text(it, style = MaterialTheme.typography.bodySmall.merge(TabularNumbers), color = st.color ?: t.text2) }
                    }
                }
                if (row.size < perRow) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The class icon in a circle tinted with the class color (decorative: the class is always written next to it). */
@Composable
fun AssetIcon(classe: AssetClass, size: Int = 40) =
    Box(Modifier.size(size.dp).clip(CircleShape).background(classe.chartColor().copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(classe.icon()), contentDescription = null, modifier = Modifier.size((size / 2).dp))
    }
