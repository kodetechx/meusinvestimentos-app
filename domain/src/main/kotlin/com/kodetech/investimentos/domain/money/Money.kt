package com.kodetech.investimentos.domain.money

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** INV-BR-01: every rate and factor is computed with this context; amounts are rounded only by [money]. */
val MC: MathContext = MathContext(34, RoundingMode.HALF_EVEN)

val HUNDRED: BigDecimal = BigDecimal(100)

/** Rounds to centavos (HALF_EVEN). Use only when a value is displayed or stored as an amount. */
fun BigDecimal.money(): BigDecimal = setScale(2, RoundingMode.HALF_EVEN)

private const val MINUS = "−"
private val PT_BR = DecimalFormatSymbols(Locale.forLanguageTag("pt-BR"))

private fun twoDecimals(v: BigDecimal): String =
    DecimalFormat("#,##0.00", PT_BR).apply { roundingMode = RoundingMode.HALF_EVEN }.format(v.abs())

/** "R$ 2.184,60"; negatives as "− R$ 35,30". */
fun formatBrl(v: BigDecimal): String {
    val r = v.money()
    return (if (r.signum() < 0) "$MINUS " else "") + "R$ " + twoDecimals(r)
}

/**
 * Short amount for chart axes: "R$ 1,2 mi", "R$ 120 mil", "R$ 8,5 mil", "R$ 540", "R$ 10,26" (under R$ 100 keeps
 * centavos, so close prices do not collapse into one label).
 */
fun formatBrlCompact(v: BigDecimal): String {
    val a = v.abs()
    fun short(x: BigDecimal, decimals: Int) =
        DecimalFormat(if (decimals == 0) "#,##0" else "#,##0.0", PT_BR).apply { roundingMode = RoundingMode.HALF_EVEN }.format(x)
    val body = when {
        a >= BigDecimal(1_000_000) -> short(a.divide(BigDecimal(1_000_000), MC), 1).removeSuffix(",0") + " mi"
        a >= BigDecimal(1_000) -> a.divide(BigDecimal(1_000), MC).let { short(it, if (it < BigDecimal.TEN) 1 else 0).removeSuffix(",0") } + " mil"
        a >= HUNDRED -> short(a, 0)
        else -> twoDecimals(a)
    }
    return (if (v.signum() < 0) "$MINUS " else "") + "R$ " + body
}

/** "+ R$ 182,40", "− R$ 35,30", "R$ 0,00". */
fun formatBrlSigned(v: BigDecimal): String {
    val r = v.money()
    return when (r.signum()) {
        1 -> "+ R$ " + twoDecimals(r)
        -1 -> "$MINUS R$ " + twoDecimals(r)
        else -> "R$ 0,00"
    }
}

/** "+ 0,92%", "− 1,62%", "0,00%". Input is already in percent. */
fun formatPctSigned(pct: BigDecimal): String {
    val r = pct.setScale(2, RoundingMode.HALF_EVEN)
    return when (r.signum()) {
        1 -> "+ " + twoDecimals(r) + "%"
        -1 -> "$MINUS " + twoDecimals(r) + "%"
        else -> "0,00%"
    }
}

/** High-precision ln/exp/pow so fractional powers (DU/252) never use binary floating point (INV-BR-01). */
object BigMath {
    private val WORK = MathContext(60, RoundingMode.HALF_EVEN)
    private val EPS = BigDecimal("1e-58")
    private val TWO = BigDecimal(2)
    private val LN2: BigDecimal by lazy { lnSeries(TWO) }

    /** ln(y) for y in [1, 2] via 2·atanh((y−1)/(y+1)). */
    private fun lnSeries(y: BigDecimal): BigDecimal {
        val z = (y - BigDecimal.ONE).divide(y + BigDecimal.ONE, WORK)
        val z2 = z.multiply(z, WORK)
        var term = z
        var sum = BigDecimal.ZERO
        var n = 1
        while (true) {
            val t = term.divide(BigDecimal(n), WORK)
            if (t.abs() < EPS) break
            sum = sum.add(t, WORK)
            term = term.multiply(z2, WORK)
            n += 2
        }
        return sum.multiply(TWO, WORK)
    }

    fun ln(x: BigDecimal): BigDecimal {
        require(x.signum() > 0) { "ln of non-positive" }
        var y = x
        var k = 0
        while (y >= TWO) { y = y.divide(TWO, WORK); k++ }
        while (y < BigDecimal.ONE) { y = y.multiply(TWO, WORK); k-- }
        return lnSeries(y).add(LN2.multiply(BigDecimal(k), WORK), WORK)
    }

    fun exp(x: BigDecimal): BigDecimal {
        var k = 0
        var r = x
        val half = BigDecimal("0.5")
        while (r.abs() > half) { r = r.divide(TWO, WORK); k++ }
        var term = BigDecimal.ONE
        var sum = BigDecimal.ONE
        var n = 1
        while (true) {
            term = term.multiply(r, WORK).divide(BigDecimal(n), WORK)
            if (term.abs() < EPS) break
            sum = sum.add(term, WORK)
            n++
        }
        repeat(k) { sum = sum.multiply(sum, WORK) }
        return sum.round(MC)
    }

    /** base^exponent for base > 0. */
    fun pow(base: BigDecimal, exponent: BigDecimal): BigDecimal {
        if (exponent.signum() == 0) return BigDecimal.ONE
        if (exponent.stripTrailingZeros().scale() <= 0 && exponent.abs() <= BigDecimal(999)) {
            return base.pow(exponent.intValueExact(), MC)
        }
        return exp(exponent.multiply(ln(base), WORK))
    }
}

/** "13,65%" (unsigned display of a rate, negatives with U+2212). Input is already in percent. */
fun formatPct(pct: BigDecimal): String {
    val r = pct.setScale(2, RoundingMode.HALF_EVEN)
    return (if (r.signum() < 0) "$MINUS " else "") + twoDecimals(r) + "%"
}
