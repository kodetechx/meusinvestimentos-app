package com.kodetech.investimentos.domain.assets

import java.text.Normalizer

enum class ValuationMethod { MARKET_QUOTE, INDEXER_CURVE, SAVINGS_RULE, CVM_QUOTA, MANUAL }

/** §9.2. Labels live in the app's strings.xml (INV-R12). */
enum class IncomeProfile { PAGA_TODO_MES, RENDE_NO_ANIVERSARIO, RENDE_TODO_DIA, PAGA_A_CADA_6_MESES, PAGA_AS_VEZES, SO_PRECO }

enum class Indexador { CDI, SELIC, IPCA, PRE }

enum class Cupom { NONE, SEMIANNUAL }

/** §9.1 catalog. */
enum class AssetClass(val method: ValuationMethod, private val profile: IncomeProfile) {
    ACOES(ValuationMethod.MARKET_QUOTE, IncomeProfile.PAGA_AS_VEZES),
    FII(ValuationMethod.MARKET_QUOTE, IncomeProfile.PAGA_TODO_MES),
    ETF(ValuationMethod.MARKET_QUOTE, IncomeProfile.SO_PRECO),
    BDR(ValuationMethod.MARKET_QUOTE, IncomeProfile.PAGA_AS_VEZES),
    TESOURO(ValuationMethod.INDEXER_CURVE, IncomeProfile.RENDE_TODO_DIA),
    CDB_LC(ValuationMethod.INDEXER_CURVE, IncomeProfile.RENDE_TODO_DIA),
    LCI_LCA(ValuationMethod.INDEXER_CURVE, IncomeProfile.RENDE_TODO_DIA),
    DEBENTURES_CRI_CRA(ValuationMethod.INDEXER_CURVE, IncomeProfile.RENDE_TODO_DIA),
    POUPANCA(ValuationMethod.SAVINGS_RULE, IncomeProfile.RENDE_NO_ANIVERSARIO),
    FUNDO(ValuationMethod.CVM_QUOTA, IncomeProfile.RENDE_TODO_DIA),
    CRIPTO(ValuationMethod.MARKET_QUOTE, IncomeProfile.SO_PRECO),
    // shortcut: "Outro" has no catalog default; the form makes the user choose, SO_PRECO is only the pre-selection.
    OUTRO(ValuationMethod.MANUAL, IncomeProfile.SO_PRECO);

    val isB3Listed get() = this == ACOES || this == FII || this == ETF || this == BDR

    fun defaultProfile(cupom: Cupom = Cupom.NONE): IncomeProfile =
        if (method == ValuationMethod.INDEXER_CURVE && cupom == Cupom.SEMIANNUAL) IncomeProfile.PAGA_A_CADA_6_MESES else profile
}

/** INV-BR-09: "knri11 " → "KNRI11". */
fun normalizeTicker(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace(Regex("\\s"), "")
        .uppercase()

/** INV-BR-09: 14 digits with valid check digits, or null ("CNPJ inválido"). */
fun normalizeCnpj(raw: String): String? {
    val d = raw.filter(Char::isDigit)
    if (d.length != 14 || d.all { it == d[0] }) return null
    fun check(len: Int): Int {
        val weights = if (len == 12) intArrayOf(5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2) else intArrayOf(6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2)
        val sum = (0 until len).sumOf { (d[it] - '0') * weights[it] }
        val r = sum % 11
        return if (r < 2) 0 else 11 - r
    }
    return if (check(12) == d[12] - '0' && check(13) == d[13] - '0') d else null
}

/** The kind of investment, for the Carteira donut: what the class is, never a guess about the asset. */
enum class AssetGroup { RENDA_FIXA, RENDA_VARIAVEL, INTERNACIONAL, FUNDOS, CRIPTO, OUTROS }

/** shortcut: an ETF is "renda variável" even if it follows a foreign index (IVVB11); add a per-asset choice if users ask. */
val AssetClass.group: AssetGroup
    get() = when (this) {
        AssetClass.TESOURO, AssetClass.CDB_LC, AssetClass.LCI_LCA, AssetClass.DEBENTURES_CRI_CRA, AssetClass.POUPANCA -> AssetGroup.RENDA_FIXA
        AssetClass.ACOES, AssetClass.FII, AssetClass.ETF -> AssetGroup.RENDA_VARIAVEL
        AssetClass.BDR -> AssetGroup.INTERNACIONAL
        AssetClass.FUNDO -> AssetGroup.FUNDOS
        AssetClass.CRIPTO -> AssetGroup.CRIPTO
        AssetClass.OUTRO -> AssetGroup.OUTROS
    }
