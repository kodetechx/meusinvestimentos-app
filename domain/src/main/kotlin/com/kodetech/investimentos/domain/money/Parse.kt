package com.kodetech.investimentos.domain.money

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

private val THOUSANDS_ONLY = Regex("""^\d{1,3}(\.\d{3})+$""")

/**
 * Parses a number typed in pt-BR: "1.234,56", "1234,56", "0,5", "1.500" (= 1500).
 * Without a comma, a lone dot is read as a decimal point ("150.5"). Null when not a number.
 */
fun parseDecimalBr(raw: String): BigDecimal? {
    val s = raw.trim().removePrefix("R$").trim().replace(" ", "")
    if (s.isEmpty()) return null
    val normalized = when {
        ',' in s -> s.replace(".", "").replace(',', '.')
        THOUSANDS_ONLY.matches(s) -> s.replace(".", "")
        else -> s
    }
    return normalized.toBigDecimalOrNull()
}

/** Quantity without trailing zeros, pt-BR: "10", "0,5", "1.250,12345678". */
fun formatQuantity(q: BigDecimal): String =
    DecimalFormat("#,##0.########", DecimalFormatSymbols(Locale.forLanguageTag("pt-BR"))).format(q)

/** Plain pt-BR decimal for form fields: "1234,56" (no grouping, so it parses back exactly). */
fun formatDecimalInput(v: BigDecimal): String = v.stripTrailingZeros().toPlainString().replace('.', ',')
