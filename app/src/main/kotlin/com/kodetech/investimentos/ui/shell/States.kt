package com.kodetech.investimentos.ui.shell

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.db.DailyFetchLogEntity
import com.kodetech.investimentos.data.market.FetchStatus
import com.kodetech.investimentos.data.market.Source
import com.kodetech.investimentos.ui.theme.LocalTokens
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** INV-BR-62: the bar above a tab's content. */
sealed interface StatusBarState {
    /** "Sem conexão · dados de 15/12 18:31"; [since] = last successful download. */
    data class Offline(val since: Instant?) : StatusBarState
    /** What failed (sources); the rest keeps working. */
    data class Failed(val sources: List<Source>) : StatusBarState
}

/** Offline wins; otherwise a source whose latest log is an error. */
fun statusBar(online: Boolean, logs: List<DailyFetchLogEntity>): StatusBarState? {
    val latest = logs.groupBy { it.source }.mapValues { (_, l) -> l.maxBy { it.refDate } }
    if (!online) return StatusBarState.Offline(logs.filter { it.status == FetchStatus.OK.name }.mapNotNull { it.finishedAt }.maxOrNull())
    val failed = latest.values.filter { it.status == FetchStatus.ERROR.name }.mapNotNull { runCatching { Source.valueOf(it.source) }.getOrNull() }
    return if (failed.isEmpty()) null else StatusBarState.Failed(failed.sorted())
}

/** Whether the phone has a validated internet connection, as a flow. */
fun Context.onlineFlow(): Flow<Boolean> = callbackFlow {
    val cm = getSystemService(ConnectivityManager::class.java)
    fun now() = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    val cb = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySend(now()) }
        override fun onLost(network: Network) { trySend(now()) }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(now()) }
    }
    trySend(now())
    cm.registerDefaultNetworkCallback(cb)
    awaitClose { cm.unregisterNetworkCallback(cb) }
}.distinctUntilChanged()

private val BAR_TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm")

@Composable
fun StatusBar(state: StatusBarState?, onRetry: () -> Unit) {
    val t = LocalTokens.current
    when (state) {
        null -> {}
        is StatusBarState.Offline -> Text(
            state.since?.let { stringResource(R.string.sem_conexao_dados, BAR_TIME.format(it.atZone(ZoneId.of("America/Sao_Paulo")))) }
                ?: stringResource(R.string.sem_conexao),
            style = MaterialTheme.typography.bodySmall,
            color = t.text2,
            modifier = Modifier.fillMaxWidth().background(t.surface2).padding(horizontal = 16.dp, vertical = 6.dp),
        )
        is StatusBarState.Failed -> {
            val names = state.sources.map { stringResource(sourceLabel(it)) }.joinToString(", ")
            val msg = @Composable { m: Modifier -> Text(stringResource(R.string.erro_fontes, names), style = MaterialTheme.typography.bodySmall, color = t.text2, modifier = m) }
            val retry = @Composable { TextButton(onClick = onRetry) { Text(stringResource(R.string.tentar_novamente)) } }
            val box = Modifier.fillMaxWidth().background(t.surface2).padding(start = 16.dp, end = 4.dp)
            // large fonts: the button goes below, so the message keeps the full width
            if (LocalDensity.current.fontScale > 1.3f) Column(box.padding(top = 6.dp), horizontalAlignment = Alignment.End) { msg(Modifier.fillMaxWidth().padding(end = 12.dp)); retry() }
            else Row(box, verticalAlignment = Alignment.CenterVertically) { msg(Modifier.weight(1f)); retry() }
        }
    }
}

private fun sourceLabel(s: Source) = when (s) {
    Source.B3 -> R.string.fonte_B3
    Source.BCB -> R.string.fonte_BCB
    Source.CVM -> R.string.fonte_CVM
    Source.MB -> R.string.fonte_MB
}

/** INV-BR-62 "carregando": skeleton blocks where the content will be, never a spinner over content. */
@Composable
fun Skeleton(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.carregando)
    val c = LocalTokens.current.surface2
    Column(modifier.fillMaxSize().padding(16.dp).semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(0.7f to 28, 0.5f to 18, 1f to 120, 1f to 56, 1f to 56, 1f to 56).forEach { (w, h) ->
            Box(Modifier.fillMaxWidth(w).height(h.dp).clip(RoundedCornerShape(8.dp)).background(c))
        }
    }
}
