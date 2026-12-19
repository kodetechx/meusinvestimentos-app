package com.kodetech.investimentos.ui.historico

import com.kodetech.investimentos.ui.common.brl
import com.kodetech.investimentos.ui.common.brlSigned
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import com.kodetech.investimentos.ui.common.nbsp
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryError
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.money.formatQuantity
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.common.message
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.ui.theme.TabularNumbers
import com.kodetech.investimentos.ui.units
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MINUS = "−"
private val MONTH_BR = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", Locale.forLanguageTag("pt-BR"))

class HistoryViewModel(private val app: InvestimentosApp) : ViewModel() {
    val data = combine(app.portfolio.entries, app.portfolio.assets) { e, a -> e to a.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var deleteError by mutableStateOf<Pair<EntryError, HistoryRow>?>(null)

    fun delete(row: HistoryRow, onDeleted: (Entry) -> Unit) = viewModelScope.launch {
        val (err, deleted) = app.portfolio.delete(row.entry.id)
        if (err != null) deleteError = err to row
        deleted?.let(onDeleted)
    }

    fun restore(e: Entry) = viewModelScope.launch { app.portfolio.restore(e) }
}

@Composable
fun HistoryScreen(vm: HistoryViewModel, snackbar: SnackbarHostState, onEdit: (Entry) -> Unit, modifier: Modifier = Modifier) {
    val data by vm.data.collectAsState()
    val (entries, assets) = data ?: run { com.kodetech.investimentos.ui.shell.Skeleton(modifier); return }
    var filter by remember { mutableStateOf(HistoryFilter()) }
    var confirm by remember { mutableStateOf<HistoryRow?>(null) }
    val scope = rememberCoroutineScope()
    val deletedMsg = stringResource(R.string.excluido)
    val undo = stringResource(R.string.desfazer)

    val doDelete = { row: HistoryRow ->
        vm.delete(row) { deleted ->
            scope.launch {
                // INV-BR-17: "Lançamento excluído · Desfazer" for 5 seconds
                val r = withTimeoutOrNull(5_000) { snackbar.showSnackbar(deletedMsg, undo, duration = SnackbarDuration.Indefinite) }
                if (r == null) snackbar.currentSnackbarData?.dismiss()
                if (r == SnackbarResult.ActionPerformed) vm.restore(deleted)
            }
        }
        Unit
    }

    Column(modifier.fillMaxSize()) {
        if (entries.isEmpty()) {
            com.kodetech.investimentos.ui.shell.EmptyState()
            return@Column
        }
        Filters(filter, entries, assets.values.sortedBy { it.nome.lowercase() }) { filter = it }
        val groups = remember(entries, assets, filter) { filterHistory(entries, assets, filter) }
        if (groups.isEmpty()) {
            Text(stringResource(R.string.historico_vazio_filtro), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            groups.forEach { (month, rows) ->
                stickyHeader(key = month.toString()) {
                    Text(
                        month.format(MONTH_BR).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                            .padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                    )
                }
                items(rows, key = { it.entry.id }) { row ->
                    // a deleted or restored entry slides the rows around it instead of jumping
                    Column(Modifier.animateItem()) {
                        SwipeRow(row, onEdit = { onEdit(row.entry) }, onDelete = { confirm = row })
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    confirm?.let { row ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.excluir_titulo)) },
            text = { Text(stringResource(R.string.excluir_texto, stringResource(row.entry.tipo.label(row.asset.classe)), row.asset.nome, row.entry.data.br())) },
            confirmButton = { TextButton(onClick = { confirm = null; doDelete(row) }) { Text(stringResource(R.string.excluir)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
    vm.deleteError?.let { (err, row) ->
        AlertDialog(
            onDismissRequest = { vm.deleteError = null },
            text = { Text(err.message(row.asset.nome, row.asset.classe.units())) },
            confirmButton = { TextButton(onClick = { vm.deleteError = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeRow(row: HistoryRow, onEdit: () -> Unit, onDelete: () -> Unit) {
    val currentOnDelete by rememberUpdatedState(onDelete)
    // never settle as dismissed: the row snaps back and the confirmation dialog decides (INV-BR-17)
    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) currentOnDelete()
        it == SwipeToDismissBoxValue.Settled
    })
    val deleteLabel = stringResource(R.string.excluir)
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Icon(painterResource(R.drawable.ic_trash_2), contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        // TalkBack has no swipe: offer delete as an action
        modifier = Modifier.semantics { customActions = listOf(CustomAccessibilityAction(deleteLabel) { onDelete(); true }) },
    ) {
        EntryRow(row, onEdit)
    }
}

@Composable
private fun EntryRow(row: HistoryRow, onClick: () -> Unit) {
    val e = row.entry
    val detail = when (e.tipo) {
        EntryType.COMPRA, EntryType.VENDA ->
            stringResource(R.string.qtd_x_preco, formatQuantity(e.quantidade!!), brl(e.preco!!).nbsp())
        EntryType.PROVENTO -> e.subtipoProvento?.let { stringResource(it.label()) }
        EntryType.EVENTO -> e.subtipoEvento?.let { stringResource(it.label()) }
        else -> e.quantidade?.let { formatQuantity(it) }
    }
    val amount = when (e.tipo) {
        EntryType.AJUSTE_SALDO -> stringResource(R.string.saldo_x, brl(e.valor))
        EntryType.EVENTO -> if (e.subtipoEvento == EventKind.BONIFICACAO) stringResource(R.string.evento_recebidas, formatQuantity(e.quantidade!!))
        else e.fator!!.let { f ->
            if (f >= java.math.BigDecimal.ONE) stringResource(R.string.evento_fator, "1", formatQuantity(f))
            else stringResource(R.string.evento_fator, formatQuantity(java.math.BigDecimal.ONE.divide(f, com.kodetech.investimentos.domain.money.MC)), "1")
        }
        else -> when (e.tipo.flow) {
            Flow.OUT -> "$MINUS " + brl(e.valor)
            Flow.IN -> "+ " + brl(e.valor)
            Flow.NEUTRAL -> brl(e.valor)
        }
    }.nbsp()
    // §12 font scale up to 200%: the amount goes under the name instead of squeezing it
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        com.kodetech.investimentos.ui.common.AssetIcon(row.asset.classe, 36)
        Column(Modifier.weight(1f)) {
            Text(row.asset.nome, style = MaterialTheme.typography.bodyLarge)
            if (stacked) Text(amount, style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers))
            Text(
                listOfNotNull(e.data.br(), stringResource(e.tipo.label(row.asset.classe)), detail).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!stacked) Text(amount, style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers))
    }
}

/** INV-RF11.2: asset, class, type and month filters, plus search by asset name. */
@Composable
private fun Filters(
    f: HistoryFilter,
    entries: List<Entry>,
    assets: List<com.kodetech.investimentos.domain.assets.Asset>,
    onChange: (HistoryFilter) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf(f.query) }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it; onChange(f.copy(query = it)) },
        label = { Text(stringResource(R.string.buscar_ativo)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
    val all = stringResource(R.string.filtro_todos)
    val months = remember(entries) { entries.map { YearMonth.from(it.data) }.distinct() }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterMenu(R.string.filtro_ativo, f.assetId?.let { id -> assets.firstOrNull { it.id == id }?.nome }, all,
                listOf(null) + assets.map { it.id }, { id -> id?.let { i -> assets.first { it.id == i }.nome } ?: all }) { onChange(f.copy(assetId = it)) }
        }
        item {
            val classes = assets.map { it.classe }.distinct()
            FilterMenu(R.string.filtro_classe, f.classe?.let { stringResource(it.label()) }, all,
                listOf(null) + classes, { c -> c?.let { stringResource(it.label()) } ?: all }) { onChange(f.copy(classe = it)) }
        }
        item {
            FilterMenu(R.string.filtro_tipo, f.tipo?.let { stringResource(it.label()) }, all,
                listOf(null) + EntryType.entries, { t -> t?.let { stringResource(it.label()) } ?: all }) { onChange(f.copy(tipo = it)) }
        }
        item {
            FilterMenu(R.string.filtro_mes, f.month?.format(MONTH_BR), all,
                listOf(null) + months, { m -> m?.format(MONTH_BR) ?: all }) { onChange(f.copy(month = it)) }
        }
    }
}

@Composable
private fun <T> FilterMenu(label: Int, current: String?, all: String, options: List<T?>, text: @Composable (T?) -> String, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = current != null,
            onClick = { open = true },
            label = { Text(stringResource(label) + ": " + (current ?: all)) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_chevron_down), contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { onSelect(o); open = false }) }
        }
    }
}
