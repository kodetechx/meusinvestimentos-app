package com.kodetech.investimentos.ui.carteira

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.money.formatPct
import com.kodetech.investimentos.domain.money.formatQuantity
import com.kodetech.investimentos.ui.theme.LocalTokens
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")
fun LocalDate.dayMonth(): String = format(DAY_MONTH)

/** Result colors: success/danger text tokens; zero stays neutral. */
@Composable
fun resultColor(v: BigDecimal?): Color = when (v?.signum()) {
    1 -> LocalTokens.current.successText
    -1 -> LocalTokens.current.dangerText
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Last-session change colors (up/down tokens). */
@Composable
fun changeColor(v: BigDecimal?): Color = when (v?.signum()) {
    1 -> LocalTokens.current.up
    -1 -> LocalTokens.current.down
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** INV-RF09.2: "110% do CDI", "Selic + 0,10%", "IPCA + 6,50%", "12,50% a.a.". */
@Composable
fun rateText(a: Asset): String? {
    val t = a.taxa
    return when (a.indexador) {
        Indexador.CDI -> t?.let { stringResource(R.string.taxa_cdi, formatQuantity(it)) }
        Indexador.SELIC -> if (t == null || t.signum() == 0) stringResource(R.string.taxa_selic_pura) else stringResource(R.string.taxa_selic, formatPct(t).removeSuffix("%"))
        Indexador.IPCA -> t?.let { stringResource(R.string.taxa_ipca, formatPct(it).removeSuffix("%")) }
        Indexador.PRE -> t?.let { stringResource(R.string.taxa_pre, formatPct(it).removeSuffix("%")) }
        null -> null
    }
}
