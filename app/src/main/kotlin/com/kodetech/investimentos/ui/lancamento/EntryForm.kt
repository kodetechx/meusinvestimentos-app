package com.kodetech.investimentos.ui.lancamento

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Cupom
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.assets.ValuationMethod
import com.kodetech.investimentos.domain.assets.normalizeCnpj
import com.kodetech.investimentos.domain.assets.normalizeTicker
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.entries.ProventoKind
import com.kodetech.investimentos.domain.money.MC
import com.kodetech.investimentos.domain.money.formatDecimalInput
import com.kodetech.investimentos.domain.money.money
import com.kodetech.investimentos.domain.money.parseDecimalBr
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** Which form a class uses (§10.3). */
enum class Family { MARKET, CURVE, SAVINGS, FUND, MANUAL }

val AssetClass.family: Family
    get() = when (method) {
        ValuationMethod.MARKET_QUOTE -> Family.MARKET
        ValuationMethod.INDEXER_CURVE -> Family.CURVE
        ValuationMethod.SAVINGS_RULE -> Family.SAVINGS
        ValuationMethod.CVM_QUOTA -> Family.FUND
        ValuationMethod.MANUAL -> Family.MANUAL
    }

enum class Field { CODIGO, NOME, TAXA, VENCIMENTO, PERFIL, QUANTIDADE, PRECO, TOTAL, CUSTOS, VALOR, DE, PARA }
enum class Problem { REQUIRED, NUMBER, POSITIVE, CNPJ }

sealed interface BuildResult {
    data class Ok(val asset: Asset, val entry: Entry) : BuildResult
    data class Invalid(val problems: Map<Field, Problem>) : BuildResult
}

/** Everything the "Novo lançamento" form holds, as typed. [asset] is the existing asset being used, if any. */
data class EntryForm(
    val classe: AssetClass,
    val data: LocalDate,
    val tipo: EntryType = if (classe.family == Family.MARKET) EntryType.COMPRA else EntryType.APLICACAO,
    val asset: Asset? = null,
    val codigo: String = "",
    val nome: String = "",
    val emissor: String = "",
    val indexador: Indexador = if (classe == AssetClass.TESOURO) Indexador.SELIC else Indexador.CDI,
    val taxa: String = "",
    val vencimento: LocalDate? = null,
    val cupom: Boolean = false,
    val perfil: IncomeProfile? = null,
    val quantidade: String = "",
    val preco: String = "",
    val total: String = "",
    val custos: String = "",
    val valor: String = "",
    val provento: ProventoKind = proventoKinds(classe).first(),
    val evento: EventKind = EventKind.DESDOBRAMENTO,
    val de: String = "1",
    val para: String = "",
    val notes: String = "",
    val editingId: String? = null,
    val criadoEm: Instant = Instant.EPOCH,
) {
    val allowedTypes: List<EntryType>
        get() = when (classe.family) {
            Family.MARKET -> if (classe == AssetClass.CRIPTO) listOf(EntryType.COMPRA, EntryType.VENDA)
            else listOf(EntryType.COMPRA, EntryType.VENDA, EntryType.PROVENTO, EntryType.EVENTO)
            Family.CURVE -> listOf(EntryType.APLICACAO, EntryType.RESGATE, EntryType.PROVENTO, EntryType.AJUSTE_SALDO)
            else -> listOf(EntryType.APLICACAO, EntryType.RESGATE, EntryType.AJUSTE_SALDO)
        }

    /** INV-BR-78: Tesouro may carry its number of titles, so a sale removes that fraction. */
    val asksTitulos: Boolean get() = classe == AssetClass.TESOURO && (tipo == EntryType.APLICACAO || tipo == EntryType.RESGATE)

    val showsCupom: Boolean get() = classe == AssetClass.TESOURO || classe == AssetClass.DEBENTURES_CRI_CRA

    /** Default total for a trade: quantidade × preço (INV-RF03 "total optional"). */
    val computedTotal: BigDecimal?
        get() {
            val q = parseDecimalBr(quantidade) ?: return null
            val p = parseDecimalBr(preco) ?: return null
            return q.multiply(p, MC).money()
        }

    /** INV-BR-16: choosing an existing asset fills its fields. */
    fun withAsset(a: Asset): EntryForm = copy(
        asset = a, codigo = a.codigo, nome = a.nome, emissor = a.emissor.orEmpty(),
        indexador = a.indexador ?: indexador, taxa = a.taxa?.let(::formatDecimalInput).orEmpty(),
        vencimento = a.vencimento, cupom = a.cupom == Cupom.SEMIANNUAL, perfil = a.profileOverride,
    )

    fun build(newId: () -> String): BuildResult {
        val problems = linkedMapOf<Field, Problem>()

        fun required(f: Field, s: String, positive: Boolean = true): BigDecimal? {
            if (s.isBlank()) { problems[f] = Problem.REQUIRED; return null }
            val v = parseDecimalBr(s) ?: run { problems[f] = Problem.NUMBER; return null }
            if (positive && v.signum() <= 0) { problems[f] = Problem.POSITIVE; return null }
            return v
        }
        fun optional(f: Field, s: String): BigDecimal? {
            if (s.isBlank()) return null
            val v = parseDecimalBr(s) ?: run { problems[f] = Problem.NUMBER; return null }
            if (v.signum() < 0) { problems[f] = Problem.POSITIVE; return null }
            return v
        }

        // --- asset (§9.1, INV-BR-09) ---
        var code = ""
        var name = nome.trim()
        when (classe.family) {
            Family.MARKET -> {
                code = normalizeTicker(codigo)
                if (code.isEmpty()) problems[Field.CODIGO] = Problem.REQUIRED
                name = code
            }
            Family.FUND -> {
                if (codigo.isBlank()) problems[Field.CODIGO] = Problem.REQUIRED
                else code = normalizeCnpj(codigo) ?: "".also { problems[Field.CODIGO] = Problem.CNPJ }
                if (name.isEmpty()) problems[Field.NOME] = Problem.REQUIRED
            }
            else -> {
                if (name.isEmpty()) problems[Field.NOME] = Problem.REQUIRED
                code = normalizeTicker(name)
            }
        }
        var taxaV: BigDecimal? = null
        if (classe.family == Family.CURVE) {
            taxaV = if (indexador == Indexador.SELIC) optional(Field.TAXA, taxa) else required(Field.TAXA, taxa)
            if (vencimento == null) problems[Field.VENCIMENTO] = Problem.REQUIRED
        }
        if (classe.family == Family.MANUAL && perfil == null) problems[Field.PERFIL] = Problem.REQUIRED

        // --- entry (§10.3) ---
        var valorV: BigDecimal = BigDecimal.ZERO
        var qtdV: BigDecimal? = null
        var precoV: BigDecimal? = null
        var fatorV: BigDecimal? = null
        val custosV = if (tipo == EntryType.COMPRA || tipo == EntryType.VENDA) optional(Field.CUSTOS, custos) else null
        when (tipo) {
            EntryType.COMPRA, EntryType.VENDA -> {
                qtdV = required(Field.QUANTIDADE, quantidade)
                precoV = required(Field.PRECO, preco)
                val t = optional(Field.TOTAL, total)
                if (t != null && t.signum() == 0) problems[Field.TOTAL] = Problem.POSITIVE
                valorV = (t ?: computedTotal ?: BigDecimal.ZERO).money()
            }
            EntryType.EVENTO -> when (evento) {
                EventKind.BONIFICACAO -> {
                    qtdV = required(Field.QUANTIDADE, quantidade)
                    valorV = (optional(Field.VALOR, valor) ?: BigDecimal.ZERO).money()
                }
                else -> {
                    val d = required(Field.DE, de)
                    val p = required(Field.PARA, para)
                    if (d != null && p != null) fatorV = p.divide(d, MC)
                }
            }
            else -> {
                valorV = required(Field.VALOR, valor)?.money() ?: BigDecimal.ZERO
                if ((classe.family == Family.FUND && tipo != EntryType.AJUSTE_SALDO) || asksTitulos) qtdV = optional(Field.QUANTIDADE, quantidade)
            }
        }
        if (problems.isNotEmpty()) return BuildResult.Invalid(problems)

        val base = asset
        val a = Asset(
            id = base?.id ?: newId(),
            classe = classe,
            nome = name,
            codigo = code,
            indexador = if (classe.family == Family.CURVE) indexador else null,
            taxa = taxaV,
            vencimento = if (classe.family == Family.CURVE) vencimento else null,
            emissor = emissor.trim().ifEmpty { null },
            cupom = if (showsCupom && cupom) Cupom.SEMIANNUAL else Cupom.NONE,
            profileOverride = if (classe.family == Family.MANUAL) perfil else base?.profileOverride,
            notes = base?.notes,
            arquivado = base?.arquivado ?: false,
            criadoEm = base?.criadoEm ?: Instant.EPOCH,
        )
        val e = Entry(
            id = editingId ?: newId(),
            assetId = a.id,
            data = data,
            tipo = tipo,
            valor = valorV,
            quantidade = qtdV,
            preco = precoV,
            custos = custosV?.money(),
            subtipoProvento = if (tipo == EntryType.PROVENTO) provento else null,
            subtipoEvento = if (tipo == EntryType.EVENTO) evento else null,
            fator = fatorV,
            notes = notes.trim().ifEmpty { null },
            criadoEm = criadoEm,
        )
        return BuildResult.Ok(a, e)
    }

    companion object {
        fun proventoKinds(c: AssetClass): List<ProventoKind> = when {
            c.family == Family.CURVE -> listOf(ProventoKind.JUROS, ProventoKind.AMORTIZACAO)
            c == AssetClass.FII -> listOf(ProventoKind.RENDIMENTO, ProventoKind.AMORTIZACAO)
            else -> listOf(ProventoKind.DIVIDENDO, ProventoKind.JCP, ProventoKind.RENDIMENTO, ProventoKind.AMORTIZACAO)
        }

        /** "Editar" reopens the same form, filled (INV-BR-17). */
        fun edit(a: Asset, e: Entry): EntryForm {
            val f = EntryForm(classe = a.classe, data = e.data, tipo = e.tipo).withAsset(a)
            val fmt = { v: BigDecimal? -> v?.let(::formatDecimalInput).orEmpty() }
            val (de, para) = e.fator?.let { fator ->
                if (fator >= BigDecimal.ONE) "1" to fmt(fator) else fmt(BigDecimal.ONE.divide(fator, MC)) to "1"
            } ?: ("1" to "")
            return f.copy(
                quantidade = fmt(e.quantidade), preco = fmt(e.preco),
                total = if (e.tipo == EntryType.COMPRA || e.tipo == EntryType.VENDA) fmt(e.valor) else "",
                custos = fmt(e.custos),
                valor = if (e.tipo == EntryType.COMPRA || e.tipo == EntryType.VENDA) "" else fmt(e.valor),
                provento = e.subtipoProvento ?: f.provento, evento = e.subtipoEvento ?: f.evento,
                de = de, para = para, notes = e.notes.orEmpty(), editingId = e.id, criadoEm = e.criadoEm,
            )
        }
    }
}
