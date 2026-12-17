package com.kodetech.investimentos.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.entries.EntryError
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

val DATE_BR: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
fun LocalDate.br(): String = format(DATE_BR)

/** A labeled text field; [error] shown under it. Decimal fields get the numeric keyboard. */
@Composable
fun Input(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    error: String? = null,
    decimal: Boolean = false,
    modifier: Modifier = Modifier,
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(stringResource(label)) },
    isError = error != null,
    supportingText = error?.let { { Text(it) } },
    singleLine = true,
    keyboardOptions = if (decimal) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
    modifier = modifier.fillMaxWidth(),
)

/** Read-only dropdown over [options]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Choice(label: Int, options: List<T>, selected: T?, text: @Composable (T) -> String, onSelect: (T) -> Unit, error: String? = null) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = selected?.let { text(it) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { onSelect(o); open = false }) }
        }
    }
}

/** Date field that opens a picker; dates after [max] can't be chosen (INV-BR-14). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateInput(label: Int, value: LocalDate?, onChange: (LocalDate) -> Unit, max: LocalDate?, error: String? = null) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value?.br().orEmpty(),
        onValueChange = {},
        readOnly = true,
        label = { Text(stringResource(label)) },
        trailingIcon = {
            IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_calendar), contentDescription = stringResource(label)) }
        },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
    if (open) {
        val maxMillis = max?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = value?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = maxMillis == null || utcTimeMillis <= maxMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text(stringResource(R.string.salvar)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancelar)) } },
        ) { DatePicker(state) }
    }
}

/** pt-BR message for a domain validation error. */
@Composable
fun EntryError.message(assetName: String, unitsRes: Int): String = when (this) {
    EntryError.FutureDate -> stringResource(R.string.erro_data_futura)
    is EntryError.NotPositive -> stringResource(R.string.erro_positivo)
    is EntryError.Oversold -> stringResource(
        R.string.erro_vendido, com.kodetech.investimentos.domain.money.formatQuantity(available), stringResource(unitsRes), assetName, date.br(),
    )
    is EntryError.BreaksLaterSale -> stringResource(
        R.string.erro_quebra_venda, assetName, sale.data.br(), com.kodetech.investimentos.domain.money.formatQuantity(available),
    )
    is EntryError.OverWithdrawn -> stringResource(R.string.erro_resgate_maior, assetName, date.br(), brl(available))
}
