package com.kodetech.investimentos.ui.ajustes

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.ui.lock.authenticate
import com.kodetech.investimentos.ui.lock.canLock
import kotlinx.coroutines.launch

/** INV-BR-56: what is stored, what goes over the network, what never goes; export and delete; contact. */
@Composable
fun PrivacyNotice(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.priv_t_guardado to R.string.priv_guardado,
            R.string.priv_t_rede to R.string.priv_rede,
            R.string.priv_t_nunca to R.string.priv_nunca,
            R.string.priv_t_controle to R.string.priv_controle,
            R.string.priv_t_contato to R.string.priv_contato,
        ).forEach { (t, body) ->
            Text(stringResource(t), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.aviso_geral), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Enviar relatório de erro": the user picks whom to send it to (INV-BR-54). */
fun shareErrorLog(app: InvestimentosApp, launch: (Intent) -> Unit) {
    val f = app.exportFiles.write("relatorio-de-erros.txt", app.errorLog.text().ifEmpty { app.getString(R.string.priv_sem_erros) + "\n" }.toByteArray())
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.exports", f)
    launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

/** INV-BR-55: warns without a backup, asks for "APAGAR", then the device lock; then wipes and restarts on onboarding. */
@Composable
fun WipeDialog(app: InvestimentosApp, hasBackup: Boolean, onDismiss: () -> Unit) {
    val activity = androidx.activity.compose.LocalActivity.current as FragmentActivity
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    fun wipe() {
        working = true
        scope.launch {
            app.wipeAll()
            activity.startActivity(
                activity.packageManager.getLaunchIntentForPackage(activity.packageName)!!
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            // a fresh process: no repository may keep the deleted database open
            Runtime.getRuntime().exit(0)
        }
    }
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(stringResource(R.string.apagar_titulo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasBackup) Text(stringResource(R.string.apagar_sem_backup), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.apagar_texto))
                OutlinedTextField(typed, { typed = it }, singleLine = true, label = { Text(stringResource(R.string.apagar_digite)) })
            }
        },
        confirmButton = {
            TextButton(enabled = typed.trim() == "APAGAR" && !working, onClick = {
                // no screen lock on the phone: there is nothing to ask
                if (canLock(activity)) authenticate(activity, onSuccess = ::wipe, onEnd = {}) else wipe()
            }) { Text(stringResource(R.string.apagar_confirmar), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(stringResource(R.string.cancelar)) } },
    )
}
