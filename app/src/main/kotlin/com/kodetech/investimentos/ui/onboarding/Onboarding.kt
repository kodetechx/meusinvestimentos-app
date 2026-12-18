package com.kodetech.investimentos.ui.onboarding

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.ui.common.AppMark
import com.kodetech.investimentos.ui.common.actionButton
import com.kodetech.investimentos.ui.common.contentWidth

/**
 * §10.2: three screens; the first is not skippable. Never asks for name, e-mail, CPF or account (INV-RF02.1).
 * [onFinish] gets the lock choice and whether to open "Novo lançamento".
 */
/** Where the app opens after onboarding. */
enum class StartAt { CARTEIRA, NEW_ENTRY, RESTORE }

private const val STEPS = 3

@Composable
fun Onboarding(lockAvailable: Boolean, onFinish: (lockOn: Boolean, start: StartAt) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var lockOn by rememberSaveable { mutableStateOf(lockAvailable) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Centered on the screen; scrolls instead when the text is larger than it (font at 200%).
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val screen = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = screen).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.contentWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppMark()
                    StepDots(step)
                    when (step) {
                        0 -> {
                            Title(R.string.onb1_titulo)
                            Body(stringResource(R.string.onb1_texto))
                            Button(onClick = { step = 1 }, Modifier.actionButton()) { Text(stringResource(R.string.continuar)) }
                        }
                        1 -> {
                            Title(R.string.onb2_titulo)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .toggleable(lockOn, enabled = lockAvailable, role = Role.Switch) { lockOn = it }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.onb2_switch), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
                                Switch(checked = lockOn, onCheckedChange = null, enabled = lockAvailable)
                            }
                            if (!lockAvailable) Body(stringResource(R.string.onb2_sem_bloqueio), secondary = true)
                            Button(onClick = { step = 2 }, Modifier.actionButton()) { Text(stringResource(R.string.continuar)) }
                            TextButton(onClick = { lockOn = lockAvailable; step = 2 }, Modifier.actionButton()) { Text(stringResource(R.string.pular)) }
                        }
                        else -> {
                            Title(R.string.onb3_titulo)
                            Button(onClick = { onFinish(lockOn, StartAt.NEW_ENTRY) }, Modifier.actionButton()) { Text(stringResource(R.string.onb3_registrar)) }
                            OutlinedButton(onClick = { onFinish(lockOn, StartAt.RESTORE) }, Modifier.actionButton()) {
                                Text(stringResource(R.string.onb3_restaurar))
                            }
                            TextButton(onClick = { onFinish(lockOn, StartAt.CARTEIRA) }, Modifier.actionButton()) { Text(stringResource(R.string.onb3_depois)) }
                        }
                    }
                }
            }
            }
        }
    }
}

/** Where the user is: one dot per step, the current one wider. Read as "Passo 1 de 3". */
@Composable
private fun StepDots(step: Int) {
    val label = stringResource(R.string.onb_passo, step + 1, STEPS)
    Row(Modifier.clearAndSetSemantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(STEPS) { i ->
            val width by animateDpAsState(if (i == step) 24.dp else 8.dp, label = "dot")
            Box(
                Modifier.size(width, 8.dp).clip(CircleShape)
                    .background(if (i == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
            )
        }
    }
}

@Composable
private fun Title(res: Int) = Text(
    stringResource(res), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
    modifier = Modifier.semantics { heading() },
)

@Composable
private fun Body(text: String, secondary: Boolean = false) = Text(
    text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
    color = if (secondary) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
)
