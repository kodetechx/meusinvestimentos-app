package com.kodetech.investimentos.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kodetech.investimentos.domain.money.formatBrl
import com.kodetech.investimentos.domain.money.formatBrlCompact
import com.kodetech.investimentos.domain.money.formatBrlSigned
import java.math.BigDecimal

/**
 * INV-BR-57 discreet mode. Snapshot state, so every composable (and chart draw) that formatted an amount
 * recomposes when it flips. Exports (PDF/CSV) use the domain formatters and keep real values.
 */
object Discreet {
    var on by mutableStateOf(false)
    const val HIDDEN = "R$ •••••"
}

fun brl(v: BigDecimal): String = if (Discreet.on) Discreet.HIDDEN else formatBrl(v)
fun brlSigned(v: BigDecimal): String = if (Discreet.on) Discreet.HIDDEN else formatBrlSigned(v)
/** Chart axis amount; null in discreet mode, so the axis shows no value at all. */
fun brlAxis(v: BigDecimal): String? = if (Discreet.on) null else formatBrlCompact(v)

/** Keeps an amount or percentage on one line inside running text ("+ R$ 1.055,96", "(+ 0,78%)"). */
fun String.nbsp(): String = replace(' ', '\u00A0')
