package com.kodetech.investimentos.domain.assets

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * §8 Ativo. [taxa] is the rate as the user typed it, in percent: 110 for "110% do CDI",
 * 12.5 for "12,50% a.a.", 6.5 for "IPCA + 6,50%" (or a Selic title's spread).
 * [profileOverride] non-null means the user chose the profile (INV-BR-11).
 */
data class Asset(
    val id: String,
    val classe: AssetClass,
    val nome: String,
    val codigo: String,
    val indexador: Indexador? = null,
    val taxa: BigDecimal? = null,
    val vencimento: LocalDate? = null,
    val emissor: String? = null,
    val cupom: Cupom = Cupom.NONE,
    val profileOverride: IncomeProfile? = null,
    val notes: String? = null,
    val arquivado: Boolean = false,
    val criadoEm: Instant = Instant.EPOCH,
) {
    val method: ValuationMethod get() = classe.method

    /** Symbol asked from the market source: the ticker on B3, "BTC-BRL" on Mercado Bitcoin. */
    val quoteSymbol: String?
        get() = when {
            classe.isB3Listed -> com.kodetech.investimentos.domain.portfolio.b3QuoteTicker(codigo)
            classe == AssetClass.CRIPTO -> "$codigo-BRL"
            else -> null
        }

    /** INV-BR-11: the declared profile, and whether it was "definido por você". */
    val declaredProfile: IncomeProfile get() = profileOverride ?: classe.defaultProfile(cupom)
    val profileUserDefined: Boolean get() = profileOverride != null
}
