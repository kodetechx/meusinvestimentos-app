package com.kodetech.investimentos.domain.valuation

import java.math.BigDecimal
import java.time.LocalDate
import java.util.NavigableMap
import java.util.TreeMap

/** A value that may be a stand-in for data not yet published (INV-R9: "estimado"). */
data class Lookup(val value: BigDecimal, val estimado: Boolean, val date: LocalDate)

/**
 * A dated series (indicator, price or quota). [at] returns the exact date's value, else the latest
 * earlier one marked estimado; null when nothing exists on or before the date.
 */
class DatedSeries(values: Map<LocalDate, BigDecimal>) {
    private val map: NavigableMap<LocalDate, BigDecimal> = TreeMap(values)

    fun at(d: LocalDate): Lookup? = map.floorEntry(d)?.let { Lookup(it.value, it.key != d, it.key) }
    fun latest(): Lookup? = map.lastEntry()?.let { Lookup(it.value, false, it.key) }
    fun previousBefore(d: LocalDate): Lookup? = map.lowerEntry(d)?.let { Lookup(it.value, false, it.key) }
    val isEmpty get() = map.isEmpty()
    fun entries(): List<Pair<LocalDate, BigDecimal>> = map.map { it.key to it.value }

    companion object {
        val EMPTY = DatedSeries(emptyMap())
    }
}

/** A growth factor between two dates. */
data class Factor(val value: BigDecimal, val estimado: Boolean) {
    companion object { val ONE = Factor(BigDecimal.ONE, false) }
}
