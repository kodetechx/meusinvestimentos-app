package com.kodetech.investimentos.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R

/**
 * §10.2: three screens; the first is not skippable. Never asks for name, e-mail, CPF or account (INV-RF02.1).
 * [onFinish] gets the lock choice and whether to open "Novo lançamento".
 */
/** Where the app opens after onboarding. */
enum class StartAt { CARTEIRA, NEW_ENTRY, RESTORE }

@Composable
fun Onboarding(lockAvailable: Boolean, onFinish: (lockOn: Boolean, start: StartAt) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var lockOn by rememberSaveable { mutableStateOf(lockAvailable) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                0 -> {
                    Title(R.string.onb1_titulo)
                    Text(stringResource(R.string.onb1_texto), style = MaterialTheme.typography.bodyLarge)
                    // shortcut: the privacy-notice link arrives with the notice itself in P9 (INV-BR-56)
                    Button(onClick = { step = 1 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.continuar)) }
                }
                1 -> {
                    Title(R.string.onb2_titulo)
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(lockOn, enabled = lockAvailable, role = Role.Switch) { lockOn = it }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.onb2_switch), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = lockOn, onCheckedChange = null, enabled = lockAvailable)
                    }
                    if (!lockAvailable) {
                        Text(stringResource(R.string.onb2_sem_bloqueio), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = { step = 2 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.continuar)) }
                    TextButton(onClick = { lockOn = lockAvailable; step = 2 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.pular)) }
                }
                else -> {
                    Title(R.string.onb3_titulo)
                    Button(onClick = { onFinish(lockOn, StartAt.NEW_ENTRY) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb3_registrar)) }
                    // import waits for a real export of the web panel (INV-R4); see docs/acceptance/P9.md
                    OutlinedButton(onClick = {}, Modifier.fillMaxWidth(), enabled = false) {
                        Text(stringResource(R.string.onb3_importar) + " · " + stringResource(R.string.em_breve))
                    }
                    OutlinedButton(onClick = { onFinish(lockOn, StartAt.RESTORE) }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.onb3_restaurar))
                    }
                    TextButton(onClick = { onFinish(lockOn, StartAt.CARTEIRA) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb3_depois)) }
                }
            }
        }
    }
}

@Composable
private fun Title(res: Int) =
    Text(stringResource(res), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
