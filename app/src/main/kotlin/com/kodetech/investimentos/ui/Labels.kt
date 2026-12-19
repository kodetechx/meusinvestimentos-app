package com.kodetech.investimentos.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.entries.ProventoKind

/** Enum → pt-BR string resource (INV-R12: no UI text in code). */
@StringRes fun AssetClass.label(): Int = when (this) {
    AssetClass.ACOES -> R.string.classe_acoes
    AssetClass.FII -> R.string.classe_fii
    AssetClass.ETF -> R.string.classe_etf
    AssetClass.BDR -> R.string.classe_bdr
    AssetClass.TESOURO -> R.string.classe_tesouro
    AssetClass.CDB_LC -> R.string.classe_cdb_lc
    AssetClass.LCI_LCA -> R.string.classe_lci_lca
    AssetClass.DEBENTURES_CRI_CRA -> R.string.classe_debentures
    AssetClass.POUPANCA -> R.string.classe_poupanca
    AssetClass.FUNDO -> R.string.classe_fundo
    AssetClass.CRIPTO -> R.string.classe_cripto
    AssetClass.OUTRO -> R.string.classe_outro
}

@DrawableRes fun AssetClass.icon(): Int = when (this) {
    AssetClass.ACOES, AssetClass.BDR, AssetClass.ETF -> R.drawable.ic_chart_line
    AssetClass.FII -> R.drawable.ic_building
    AssetClass.TESOURO, AssetClass.CDB_LC, AssetClass.LCI_LCA, AssetClass.DEBENTURES_CRI_CRA -> R.drawable.ic_landmark
    AssetClass.POUPANCA -> R.drawable.ic_piggy_bank
    AssetClass.FUNDO -> R.drawable.ic_layers
    AssetClass.CRIPTO -> R.drawable.ic_bitcoin
    AssetClass.OUTRO -> R.drawable.ic_wallet
}

/** Unit word for "Você tem 8 cotas de KNRI11". */
@StringRes fun AssetClass.units(): Int = when (this) {
    AssetClass.ACOES, AssetClass.BDR -> R.string.unidades_acoes
    AssetClass.FII, AssetClass.ETF, AssetClass.FUNDO -> R.string.unidades_cotas
    AssetClass.TESOURO -> R.string.unidades_titulos
    else -> R.string.unidades_unidades
}

@StringRes fun IncomeProfile.label(): Int = when (this) {
    IncomeProfile.PAGA_TODO_MES -> R.string.perfil_paga_todo_mes
    IncomeProfile.RENDE_NO_ANIVERSARIO -> R.string.perfil_rende_aniversario
    IncomeProfile.RENDE_TODO_DIA -> R.string.perfil_rende_todo_dia
    IncomeProfile.PAGA_A_CADA_6_MESES -> R.string.perfil_paga_6_meses
    IncomeProfile.PAGA_AS_VEZES -> R.string.perfil_paga_as_vezes
    IncomeProfile.SO_PRECO -> R.string.perfil_so_preco
}

/** Savings call applications "Depósito" and withdrawals "Retirada" (§10.3). */
@StringRes fun EntryType.label(classe: AssetClass? = null): Int = when (this) {
    EntryType.COMPRA -> R.string.tipo_compra
    EntryType.VENDA -> R.string.tipo_venda
    EntryType.APLICACAO -> if (classe == AssetClass.POUPANCA) R.string.tipo_deposito else R.string.tipo_aplicacao
    EntryType.RESGATE -> if (classe == AssetClass.POUPANCA) R.string.tipo_retirada else R.string.tipo_resgate
    EntryType.PROVENTO -> R.string.tipo_provento
    EntryType.AJUSTE_SALDO -> R.string.tipo_ajuste
    EntryType.EVENTO -> R.string.tipo_evento
}

@StringRes fun ProventoKind.label(): Int = when (this) {
    ProventoKind.DIVIDENDO -> R.string.prov_dividendo
    ProventoKind.JCP -> R.string.prov_jcp
    ProventoKind.RENDIMENTO -> R.string.prov_rendimento
    ProventoKind.JUROS -> R.string.prov_juros
    ProventoKind.AMORTIZACAO -> R.string.prov_amortizacao
}

@StringRes fun EventKind.label(): Int = when (this) {
    EventKind.DESDOBRAMENTO -> R.string.evento_desdobramento
    EventKind.GRUPAMENTO -> R.string.evento_grupamento
    EventKind.BONIFICACAO -> R.string.evento_bonificacao
}

@StringRes fun Indexador.label(): Int = when (this) {
    Indexador.CDI -> R.string.idx_cdi
    Indexador.SELIC -> R.string.idx_selic
    Indexador.IPCA -> R.string.idx_ipca
    Indexador.PRE -> R.string.idx_pre
}

@StringRes fun com.kodetech.investimentos.domain.assets.AssetGroup.label(): Int = when (this) {
    com.kodetech.investimentos.domain.assets.AssetGroup.RENDA_FIXA -> R.string.grupo_renda_fixa
    com.kodetech.investimentos.domain.assets.AssetGroup.RENDA_VARIAVEL -> R.string.grupo_renda_variavel
    com.kodetech.investimentos.domain.assets.AssetGroup.INTERNACIONAL -> R.string.grupo_internacional
    com.kodetech.investimentos.domain.assets.AssetGroup.FUNDOS -> R.string.grupo_fundos
    com.kodetech.investimentos.domain.assets.AssetGroup.CRIPTO -> R.string.grupo_cripto
    com.kodetech.investimentos.domain.assets.AssetGroup.OUTROS -> R.string.grupo_outros
}
