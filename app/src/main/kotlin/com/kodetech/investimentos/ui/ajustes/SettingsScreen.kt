package com.kodetech.investimentos.ui.ajustes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.BuildConfig
import com.kodetech.investimentos.R
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.SettingsRepository
import com.kodetech.investimentos.data.ThemeMode
import com.kodetech.investimentos.ui.common.br
import kotlinx.coroutines.launch

/** Ajustes shell (§11.4): Aparência and Privacidade e segurança now; the other sections arrive with their phases. */
@Composable
fun SettingsScreen(settings: Settings, repo: SettingsRepository, lockAvailable: Boolean, backupDue: Boolean, onExport: () -> Unit, onPrivacyNotice: () -> Unit = {}, onSendErrors: () -> Unit = {}, onWipe: () -> Unit = {}, onDemo: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Section(R.string.aj_aparencia)
        listOf(ThemeMode.SISTEMA to R.string.tema_sistema, ThemeMode.CLARO to R.string.tema_claro, ThemeMode.ESCURO to R.string.tema_escuro)
            .forEach { (mode, label) -> Radio(label, settings.theme == mode) { scope.launch { repo.setTheme(mode) } } }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Section(R.string.aj_privacidade)
        Toggle(R.string.aj_bloqueio, settings.lockEnabled, enabled = lockAvailable || settings.lockEnabled) { scope.launch { repo.setLock(it) } }
        if (!lockAvailable) Hint(R.string.onb2_sem_bloqueio)
        if (settings.lockEnabled) {
            Text(stringResource(R.string.aj_rebloqueio), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            listOf(0 to R.string.rebloqueio_0, 1 to R.string.rebloqueio_1, 5 to R.string.rebloqueio_5, 15 to R.string.rebloqueio_15)
                .forEach { (m, label) -> Radio(label, settings.relockMinutes == m) { scope.launch { repo.setRelockMinutes(m) } } }
        }
        Toggle(R.string.aj_protecao_tela, settings.screenProtection) { scope.launch { repo.setScreenProtection(it) } }
        Toggle(R.string.aj_widget_valores, settings.widgetValues) { scope.launch { repo.setWidgetValues(it) } }
        Hint(R.string.aj_widget_valores_desc)
        Link(R.string.priv_titulo, onClick = onPrivacyNotice)
        Link(R.string.priv_enviar_erros, R.string.priv_enviar_erros_desc, onSendErrors)
        Link(R.string.apagar_titulo, onClick = onWipe, danger = true)
        // §14.3: debug builds only (DemoSeed.available)
        onDemo?.let { Link(R.string.demo_titulo, R.string.demo_desc, it) }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Section(R.string.aj_atualizacao)
        Toggle(R.string.aj_fundos_dados_moveis, settings.fundsOnMobile) { scope.launch { repo.setFundsOnMobile(it) } }
        Hint(R.string.aj_fundos_dados_moveis_desc)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onExport).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.aj_exportar), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (settings.lastBackupAt == 0L) stringResource(R.string.bk_nunca)
                else stringResource(R.string.bk_ultimo, java.time.Instant.ofEpochMilli(settings.lastBackupAt).atZone(java.time.ZoneId.of("America/Sao_Paulo")).toLocalDate().br()),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // INV-BR-53: always shown here while a backup is due
            if (backupDue) Text(stringResource(R.string.bk_lembrete), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.aj_importar), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.em_breve), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section(R.string.aj_sobre)
        Hint(text = stringResource(R.string.versao, BuildConfig.VERSION_NAME))
        Hint(R.string.aviso_geral)
        Hint(R.string.sobre_dados)
        Hint(R.string.sobre_licencas)
    }
}

@Composable
private fun Link(label: Int, desc: Int = 0, onClick: () -> Unit, danger: Boolean = false) =
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (desc != 0) Text(stringResource(desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
private fun Section(res: Int) = Text(
    stringResource(res), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
)

@Composable
private fun Hint(res: Int = 0, text: String = stringResource(res)) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
)

@Composable
private fun Toggle(label: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Switch(checked = checked, onCheckedChange = null, enabled = enabled)
}

@Composable
private fun Radio(label: Int, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    RadioButton(selected = selected, onClick = null)
    Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
}
