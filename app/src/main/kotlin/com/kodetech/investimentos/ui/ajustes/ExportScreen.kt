package com.kodetech.investimentos.ui.ajustes

import androidx.compose.foundation.layout.FlowRow
import com.kodetech.investimentos.ui.common.ButtonHeight
import com.kodetech.investimentos.ui.common.actionButton
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.importacao.B3Preview
import com.kodetech.investimentos.importacao.B3Layout
import com.kodetech.investimentos.domain.assets.Indexador
import androidx.compose.foundation.layout.heightIn
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.backup.BackupCodec
import com.kodetech.investimentos.data.backup.RestoreError
import com.kodetech.investimentos.ui.common.DateInput
import com.kodetech.investimentos.ui.common.Input
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.rendimentos.monthYear
import java.time.Instant
import java.time.ZoneId

/** Ajustes › Exportar e backup (INV-RF14.1). */
@Composable
fun ExportScreen(vm: ExportViewModel, settings: Settings, snackbar: SnackbarHostState, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    // a file action waits here while the one-time warning is shown (INV-BR-50)
    var warnThen by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun guarded(action: () -> Unit) { if (settings.exportWarned) action() else warnThen = action }

    var saving by remember { mutableStateOf<ExportKind?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val k = saving
        if (uri != null && k != null) vm.save(k, uri)
        saving = null
    }

    var askBackup by remember { mutableStateOf(false) }
    var backupPass by remember { mutableStateOf<CharArray?>(null) }
    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = backupPass
        if (uri != null && p != null) vm.backup(uri, p) else p?.fill(' ')
        backupPass = null
    }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    val b3Picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::readB3) }

    val msg = vm.message?.let { stringResource(it) }
    LaunchedEffect(msg) { if (msg != null) { snackbar.showSnackbar(msg); vm.message = null } }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Input(vm.owner, { vm.owner = it }, R.string.exp_nome_relatorio)

        Title(R.string.exp_relatorios)
        Text(stringResource(R.string.exp_rel_mes), style = MaterialTheme.typography.bodyLarge)
        Stepper(vm.month.monthYear(), R.string.rend_mes_anterior, R.string.rend_mes_seguinte,
            { vm.month = vm.month.minusMonths(1) }, { vm.month = vm.month.plusMonths(1) }, vm.month.isBefore(java.time.YearMonth.from(vm.today)))
        Actions(vm, ExportKind.PDF_MES, { k -> guarded { saving = k; saver.launch(vm.fileName(k)) } }, { k -> guarded { vm.share(k) { ctx.startActivity(it) } } })

        Text(stringResource(R.string.exp_rel_ano), style = MaterialTheme.typography.bodyLarge)
        Stepper(vm.year.toString(), R.string.ano_anterior, R.string.ano_seguinte, { vm.year-- }, { vm.year++ }, vm.year < vm.today.year)
        Actions(vm, ExportKind.PDF_ANO, { k -> guarded { saving = k; saver.launch(vm.fileName(k)) } }, { k -> guarded { vm.share(k) { ctx.startActivity(it) } } })

        Text(stringResource(R.string.exp_extrato), style = MaterialTheme.typography.bodyLarge)
        DateInput(R.string.exp_de, vm.from, { vm.from = it }, vm.today)
        DateInput(R.string.exp_ate, vm.to, { vm.to = it }, vm.today)
        Actions(vm, ExportKind.PDF_EXTRATO, { k -> guarded { saving = k; saver.launch(vm.fileName(k)) } }, { k -> guarded { vm.share(k) { ctx.startActivity(it) } } })
        HorizontalDivider()

        Title(R.string.exp_planilhas)
        listOf(ExportKind.CSV_LANCAMENTOS to R.string.exp_csv_lancamentos, ExportKind.CSV_POSICOES to R.string.exp_csv_posicoes, ExportKind.CSV_RENDIMENTOS to R.string.exp_csv_rendimentos)
            .forEach { (k, label) ->
                Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                Actions(vm, k, { guarded { saving = k; saver.launch(vm.fileName(k)) } }, { guarded { vm.share(k) { ctx.startActivity(it) } } })
            }
        HorizontalDivider()

        Title(R.string.bk_titulo)
        Text(
            if (settings.lastBackupAt == 0L) stringResource(R.string.bk_nunca)
            else stringResource(R.string.bk_ultimo, Instant.ofEpochMilli(settings.lastBackupAt).atZone(ZoneId.of("America/Sao_Paulo")).toLocalDate().br()),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(stringResource(R.string.bk_explica), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { askBackup = true }, Modifier.weight(1f).heightIn(min = ButtonHeight), enabled = !vm.busy) { Text(stringResource(R.string.bk_fazer)) }
            OutlinedButton(onClick = { restorePicker.launch(arrayOf("*/*")) }, Modifier.weight(1f).heightIn(min = ButtonHeight), enabled = !vm.busy) { Text(stringResource(R.string.bk_restaurar)) }
        }
        HorizontalDivider()

        Title(R.string.b3_titulo)
        Text(stringResource(R.string.b3_explica), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.b3_privacidade), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { b3Picker.launch(arrayOf(XLSX, "application/octet-stream")) }, Modifier.actionButton(), enabled = !vm.busy) {
            Text(stringResource(R.string.b3_escolher))
        }
    }

    vm.b3?.let { p -> B3PreviewDialog(vm, p) }
    vm.b3Result?.let { r ->
        AlertDialog(
            onDismissRequest = { vm.b3Result = null },
            title = { Text(stringResource(R.string.b3_feito_titulo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.b3_feito, r.imported, r.existing))
                    if (r.skipped.isNotEmpty()) Text(stringResource(R.string.b3_pulados, names(r.skipped)))
                    if (r.refused.isNotEmpty()) Text(stringResource(R.string.b3_recusados, names(r.refused)))
                    if (r.ignored > 0) Text(stringResource(R.string.b3_feito_ignorados, r.ignored))
                    Text(stringResource(R.string.b3_apague_arquivo), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { vm.b3Result = null }) { Text(stringResource(R.string.exp_entendi)) } },
        )
    }

    warnThen?.let { action ->
        AlertDialog(
            onDismissRequest = { warnThen = null },
            text = { Text(stringResource(R.string.exp_aviso)) },
            confirmButton = { TextButton(onClick = { vm.markWarned(); warnThen = null; action() }) { Text(stringResource(R.string.exp_entendi)) } },
            dismissButton = { TextButton(onClick = { warnThen = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }

    if (askBackup) PassphraseDialog(confirm = true, error = null, onDismiss = { askBackup = false }) { p ->
        askBackup = false
        backupPass = p
        backupSaver.launch(vm.backupName())
    }

    restoreUri?.let { uri ->
        if (vm.pending == null) PassphraseDialog(
            confirm = false,
            error = when (vm.restoreError) {
                RestoreError.WrongPassphrase -> stringResource(R.string.bk_senha_incorreta)
                RestoreError.Invalid -> stringResource(R.string.bk_invalido)
                null -> null
            },
            onDismiss = { restoreUri = null; vm.restoreError = null },
        ) { p -> vm.open(uri, p) }
    }

    vm.pending?.let { c ->
        val entries = androidx.compose.ui.res.pluralStringResource(R.plurals.bk_lancamentos, c.entries.size, c.entries.size)
        val assets = androidx.compose.ui.res.pluralStringResource(R.plurals.bk_ativos, c.assets.size, c.assets.size)
        val what = c.lastEntryDate?.let { stringResource(R.string.bk_conteudo, entries, assets, it.br()) }
            ?: stringResource(R.string.bk_conteudo_vazio, entries, assets)
        AlertDialog(
            onDismissRequest = { vm.cancelRestore(); restoreUri = null },
            title = { Text(stringResource(R.string.bk_confirmar_titulo)) },
            text = { Text(stringResource(R.string.bk_confirmar_texto, what)) },
            confirmButton = { TextButton(onClick = { vm.confirmRestore { restoreUri = null } }) { Text(stringResource(R.string.bk_restaurar_confirmar)) } },
            dismissButton = { TextButton(onClick = { vm.cancelRestore(); restoreUri = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/**
 * What will be imported (INV-BR-76): a ticker ending in 11 not in the app yet asks for its class; a new
 * fixed-income product asks for its rate and maturity, or can be skipped (INV-BR-75).
 */
@Composable
private fun B3PreviewDialog(vm: ExportViewModel, p: B3Preview) = AlertDialog(
    onDismissRequest = vm::cancelB3,
    title = { Text(stringResource(R.string.b3_confirmar_titulo)) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val x = p.extract
            if (p.from != null && p.to != null) {
                val parts = listOfNotNull(
                    if (p.compras + p.vendas > 0) stringResource(R.string.b3_parte_bolsa, p.compras, p.vendas, p.codigos.size) else null,
                    when {
                        p.tesouroResgates > 0 -> stringResource(R.string.b3_parte_tesouro_resgates, p.tesouroAplicacoes, p.tesouroResgates)
                        p.tesouroAplicacoes > 0 -> stringResource(R.string.b3_parte_tesouro, p.tesouroAplicacoes)
                        else -> null
                    },
                    if (p.rendaFixaAplicacoes > 0) stringResource(R.string.b3_parte_renda_fixa, p.rendaFixaAplicacoes) else null,
                    if (p.proventos > 0) stringResource(R.string.b3_parte_proventos, p.proventos) else null,
                )
                val layout = stringResource(if (x.layout == B3Layout.MOVIMENTACAO) R.string.b3_extrato_mov else R.string.b3_extrato_neg)
                Text(stringResource(R.string.b3_resumo, layout, p.from.br(), p.to.br(), parts.joinToString("; ")))
            } else Text(stringResource(R.string.b3_nada))
            val ignored = listOfNotNull(
                if (x.transferencias > 0) stringResource(R.string.b3_ign_transferencias, x.transferencias) else null,
                if (x.semValor > 0) stringResource(R.string.b3_ign_sem_valor, x.semValor) else null,
                if (x.incompletas > 0) stringResource(
                    if (x.layout == B3Layout.MOVIMENTACAO) R.string.b3_ign_ilegiveis else R.string.b3_ignoradas, x.incompletas,
                ) else null,
            ) + x.outros.map { (nome, n) -> stringResource(R.string.b3_ign_outro, n, nome) }
            if (ignored.isNotEmpty()) Text(stringResource(R.string.b3_ignorados, ignored.joinToString("; ")), style = MaterialTheme.typography.bodySmall)
            if (p.liquidacao) Text(stringResource(R.string.b3_liquidacao), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.b3_sem_taxas), style = MaterialTheme.typography.bodySmall)
            if (p.ask.isNotEmpty()) Text(stringResource(R.string.b3_qual_classe), style = MaterialTheme.typography.titleSmall)
            p.ask.forEach { codigo ->
                Text(codigo, style = MaterialTheme.typography.bodyLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AssetClass.FII, AssetClass.ETF, AssetClass.ACOES).forEach { c ->
                        FilterChip(
                            selected = vm.b3Classes[codigo] == c,
                            onClick = { vm.b3Classes = vm.b3Classes + (codigo to c) },
                            label = { Text(stringResource(if (c == AssetClass.ACOES) R.string.b3_unit else c.label())) },
                        )
                    }
                }
            }
            p.novas.forEach { (codigo, f) ->
                val a = vm.b3Fixas.getValue(codigo)
                fun set(n: ExportViewModel.B3Fixa) { vm.b3Fixas = vm.b3Fixas + (codigo to n) }
                HorizontalDivider()
                Text(stringResource(R.string.b3_taxa_titulo, f.nome), style = MaterialTheme.typography.titleSmall)
                FilterChip(selected = a.pular, onClick = { set(a.copy(pular = !a.pular)) }, label = { Text(stringResource(R.string.b3_pular)) })
                if (!a.pular) {
                    // Tesouro's indexer comes from its name; a bank product's is chosen here
                    if (f.classe != AssetClass.TESOURO) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Indexador.entries.forEach { i ->
                            FilterChip(selected = a.indexador == i, onClick = { set(a.copy(indexador = i)) }, label = { Text(stringResource(i.label())) })
                        }
                    }
                    val required = stringResource(R.string.erro_obrigatorio)
                    Input(
                        a.taxa, { set(a.copy(taxa = it)) },
                        when (a.indexador) {
                            Indexador.CDI -> R.string.campo_taxa_cdi
                            Indexador.SELIC -> R.string.campo_taxa_selic
                            Indexador.IPCA -> R.string.campo_taxa_ipca
                            Indexador.PRE -> R.string.campo_taxa_pre
                        },
                        error = if (a.taxaValue == null && !(a.indexador == Indexador.SELIC && a.taxa.isBlank())) required else null,
                        decimal = true,
                    )
                    DateInput(R.string.campo_vencimento, a.vencimento, { set(a.copy(vencimento = it)) }, max = null,
                        error = if (a.vencimento == null) required else null)
                }
            }
        }
    },
    confirmButton = {
        TextButton(
            onClick = vm::confirmB3,
            enabled = p.extract.trades.isNotEmpty() && !vm.busy && vm.b3Fixas.values.all { it.ok },
        ) { Text(stringResource(R.string.b3_importar)) }
    },
    dismissButton = { TextButton(onClick = vm::cancelB3) { Text(stringResource(R.string.cancelar)) } },
)

/** INV-BR-77: names when there are few, a count otherwise. */
@Composable
private fun names(l: List<String>) = if (l.size <= 5) l.joinToString(", ") else stringResource(R.string.b3_n_ativos, l.size)

@Composable
private fun Title(res: Int) = Text(
    stringResource(res), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 8.dp).semantics { heading() },
)

@Composable
private fun Actions(vm: ExportViewModel, k: ExportKind, onSave: (ExportKind) -> Unit, onShare: (ExportKind) -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onSave(k) }, Modifier.weight(1f).heightIn(min = ButtonHeight), enabled = !vm.busy) { Text(stringResource(R.string.exp_salvar)) }
        OutlinedButton(onClick = { onShare(k) }, Modifier.weight(1f).heightIn(min = ButtonHeight), enabled = !vm.busy) { Text(stringResource(R.string.exp_compartilhar)) }
    }

/** Passphrase entry; [confirm] asks twice (INV-BR-51). The CharArray is handed over and wiped by the receiver. */
@Composable
private fun PassphraseDialog(confirm: Boolean, error: String?, onDismiss: () -> Unit, onOk: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (confirm) R.string.bk_fazer else R.string.bk_restaurar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (confirm) Text(stringResource(R.string.bk_explica), style = MaterialTheme.typography.bodySmall)
                val err = local?.let { stringResource(it) } ?: error
                OutlinedTextField(a, { a = it; local = null }, label = { Text(stringResource(R.string.bk_senha)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = err != null && !confirm, supportingText = if (!confirm) err?.let { { Text(it) } } else null)
                if (confirm) OutlinedTextField(b, { b = it; local = null }, label = { Text(stringResource(R.string.bk_senha_repetir)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = err != null, supportingText = err?.let { { Text(it) } })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                local = when {
                    confirm && a.length < BackupCodec.MIN_PASSPHRASE -> R.string.bk_senha_curta
                    confirm && a != b -> R.string.bk_senha_diferente
                    else -> null
                }
                if (local == null && a.isNotEmpty()) onOk(a.toCharArray())
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Previous / value / next, with labelled chevrons (same as the month header in Rendimentos). */
@Composable
private fun Stepper(value: String, prevLabel: Int, nextLabel: Int, onPrev: () -> Unit, onNext: () -> Unit, nextEnabled: Boolean) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.IconButton(onClick = onPrev) {
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_chevron_left), stringResource(prevLabel))
        }
        Text(value, Modifier.widthIn(min = 160.dp), style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        androidx.compose.material3.IconButton(onClick = onNext, enabled = nextEnabled) {
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_chevron_left), stringResource(nextLabel),
                androidx.compose.ui.Modifier.rotate(180f))
        }
    }
}
