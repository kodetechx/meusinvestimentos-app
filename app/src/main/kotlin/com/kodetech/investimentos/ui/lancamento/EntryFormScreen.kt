package com.kodetech.investimentos.ui.lancamento

import com.kodetech.investimentos.ui.common.brl
import com.kodetech.investimentos.ui.common.brlSigned
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.ui.common.Choice
import com.kodetech.investimentos.ui.common.DateInput
import com.kodetech.investimentos.ui.common.Input
import com.kodetech.investimentos.ui.common.actionButton
import com.kodetech.investimentos.ui.common.message
import com.kodetech.investimentos.ui.icon
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.ui.units

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryFormScreen(vm: EntryFormViewModel, onClose: () -> Unit) {
    val form = vm.form
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (vm.isEdit) R.string.editar_lancamento else R.string.novo_lancamento)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.voltar))
                    }
                },
            )
        },
    ) { padding ->
        when {
            form != null -> Form(vm, form, Modifier.padding(padding), onClose)
            !vm.isEdit -> ClassPicker(Modifier.padding(padding), vm::pickClass)
        }
    }
}

/** INV-RF03.1: class first, as a grid of large icon tiles. */
@Composable
private fun ClassPicker(modifier: Modifier, onPick: (AssetClass) -> Unit) {
    Column(modifier.fillMaxSize()) {
        Text(stringResource(R.string.escolha_classe), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(AssetClass.entries) { c ->
                // every tile the same size: room for a two-line label, icon and label centered
                ElevatedCard(onClick = { onPick(c) }, modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp)) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(c.icon()), contentDescription = null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(c.label()), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(vm: EntryFormViewModel, f: EntryForm, modifier: Modifier, onClose: () -> Unit) {
    val assets by vm.assets.collectAsState()
    val messages = mapOf(
        Problem.REQUIRED to stringResource(R.string.erro_obrigatorio),
        Problem.NUMBER to stringResource(R.string.erro_numero),
        Problem.POSITIVE to stringResource(R.string.erro_positivo),
        Problem.CNPJ to stringResource(R.string.erro_cnpj),
    )
    val err = { field: Field -> vm.problems[field]?.let(messages::getValue) }
    val set = vm::update
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(f.classe.label()), style = MaterialTheme.typography.titleMedium)

        // entry type: equal chips, two per row
        f.allowedTypes.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { t ->
                    FilterChip(
                        selected = f.tipo == t, onClick = { set(f.copy(tipo = t)) },
                        label = { Text(stringResource(t.label(f.classe)), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        // asset identity (§9.1)
        val family = f.classe.family
        when (family) {
            Family.MARKET -> Input(
                f.codigo, { set(f.copy(codigo = it, asset = null)) },
                if (f.classe == AssetClass.CRIPTO) R.string.campo_cripto else R.string.campo_ticker, err(Field.CODIGO),
            )
            Family.FUND -> {
                Input(f.codigo, { set(f.copy(codigo = it, asset = null)) }, R.string.campo_cnpj, err(Field.CODIGO), decimal = true)
                Input(f.nome, { set(f.copy(nome = it)) }, R.string.campo_nome_fundo, err(Field.NOME))
            }
            else -> Input(
                f.nome, { set(f.copy(nome = it, asset = null)) },
                when (f.classe) {
                    AssetClass.TESOURO -> R.string.campo_nome_tesouro
                    AssetClass.POUPANCA -> R.string.campo_nome_banco
                    else -> R.string.campo_nome
                },
                err(Field.NOME),
            )
        }

        // INV-BR-16: suggest the user's existing assets of this class
        val typed = if (family == Family.MARKET || family == Family.FUND) f.codigo else f.nome
        val suggestions = assets.filter { it.classe == f.classe && it.id != f.asset?.id }
            .filter { typed.isBlank() || it.nome.contains(typed.trim(), ignoreCase = true) || it.codigo.contains(typed.trim(), ignoreCase = true) }
            .take(6)
        if (f.asset == null && suggestions.isNotEmpty()) {
            Text(stringResource(R.string.ativos_existentes), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { a -> SuggestionChip(onClick = { set(f.withAsset(a)) }, label = { Text(a.nome) }) }
            }
        }

        if (family == Family.CURVE) {
            Input(f.emissor, { set(f.copy(emissor = it)) }, R.string.campo_emissor)
            Choice(R.string.campo_indexador, Indexador.entries, f.indexador, { stringResource(it.label()) }, { set(f.copy(indexador = it)) })
            Input(
                f.taxa, { set(f.copy(taxa = it)) },
                when (f.indexador) {
                    Indexador.CDI -> R.string.campo_taxa_cdi
                    Indexador.SELIC -> R.string.campo_taxa_selic
                    Indexador.IPCA -> R.string.campo_taxa_ipca
                    Indexador.PRE -> R.string.campo_taxa_pre
                },
                err(Field.TAXA), decimal = true,
            )
            DateInput(R.string.campo_vencimento, f.vencimento, { set(f.copy(vencimento = it)) }, max = null, error = err(Field.VENCIMENTO))
            if (f.showsCupom) Toggle(R.string.campo_cupom, f.cupom) { set(f.copy(cupom = it)) }
        }
        if (family == Family.MANUAL) {
            Choice(R.string.campo_perfil, IncomeProfile.entries, f.perfil, { stringResource(it.label()) }, { set(f.copy(perfil = it)) }, err(Field.PERFIL))
        }

        DateInput(
            if (f.tipo == EntryType.PROVENTO) R.string.campo_data_pagamento else R.string.campo_data,
            f.data, { set(f.copy(data = it)) }, max = vm.today,
        )

        // entry fields (§10.3)
        when (f.tipo) {
            EntryType.COMPRA, EntryType.VENDA -> {
                Input(f.quantidade, { set(f.copy(quantidade = it)) }, R.string.campo_quantidade, err(Field.QUANTIDADE), decimal = true)
                Input(f.preco, { set(f.copy(preco = it)) }, R.string.campo_preco, err(Field.PRECO), decimal = true)
                Input(f.total, { set(f.copy(total = it)) }, R.string.campo_total, err(Field.TOTAL), decimal = true)
                if (f.total.isBlank()) f.computedTotal?.let {
                    Text(stringResource(R.string.total_calculado, brl(it)), style = MaterialTheme.typography.bodyMedium)
                }
                Input(f.custos, { set(f.copy(custos = it)) }, R.string.campo_custos, err(Field.CUSTOS), decimal = true)
            }
            EntryType.PROVENTO -> {
                Choice(R.string.campo_tipo_provento, EntryForm.proventoKinds(f.classe), f.provento, { stringResource(it.label()) }, { set(f.copy(provento = it)) })
                Input(f.valor, { set(f.copy(valor = it)) }, R.string.campo_valor_recebido, err(Field.VALOR), decimal = true)
            }
            EntryType.EVENTO -> {
                Choice(R.string.campo_tipo_evento, EventKind.entries, f.evento, { stringResource(it.label()) }, { set(f.copy(evento = it)) })
                if (f.evento == EventKind.BONIFICACAO) {
                    Input(f.quantidade, { set(f.copy(quantidade = it)) }, R.string.campo_qtd_recebida, err(Field.QUANTIDADE), decimal = true)
                    Input(f.valor, { set(f.copy(valor = it)) }, R.string.campo_custo_bonificacao, err(Field.VALOR), decimal = true)
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Input(f.de, { set(f.copy(de = it)) }, R.string.campo_de, err(Field.DE), decimal = true, modifier = Modifier.weight(1f))
                    Input(f.para, { set(f.copy(para = it)) }, R.string.campo_para, err(Field.PARA), decimal = true, modifier = Modifier.weight(1f))
                }
            }
            EntryType.AJUSTE_SALDO -> Input(f.valor, { set(f.copy(valor = it)) }, R.string.campo_saldo, err(Field.VALOR), decimal = true)
            else -> {
                Input(f.valor, { set(f.copy(valor = it)) }, R.string.campo_valor, err(Field.VALOR), decimal = true)
                if (family == Family.FUND) Input(f.quantidade, { set(f.copy(quantidade = it)) }, R.string.campo_cotas, err(Field.QUANTIDADE), decimal = true)
                if (f.asksTitulos) Input(f.quantidade, { set(f.copy(quantidade = it)) }, R.string.campo_titulos, err(Field.QUANTIDADE), decimal = true)
            }
        }
        Input(f.notes, { set(f.copy(notes = it)) }, R.string.campo_notas)

        vm.domainError?.let {
            val name = f.asset?.nome ?: f.codigo.uppercase().ifBlank { f.nome }
            Text(it.message(name, f.classe.units()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = { vm.save(onClose) }, enabled = !vm.saving, modifier = Modifier.padding(top = 8.dp).actionButton()) {
            Text(stringResource(R.string.salvar))
        }
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
