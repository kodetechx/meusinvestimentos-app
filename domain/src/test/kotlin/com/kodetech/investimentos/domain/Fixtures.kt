package com.kodetech.investimentos.domain

import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.money.money
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals

fun d(s: String): LocalDate = LocalDate.of(s.substring(6, 10).toInt(), s.substring(3, 5).toInt(), s.substring(0, 2).toInt())
fun bd(s: String) = BigDecimal(s)

private var seq = 0L
fun entry(
    data: String, tipo: EntryType, valor: String, qtd: String? = null, preco: String? = null,
    id: String = "e${++seq}", build: Entry.() -> Entry = { this },
) = Entry(id, "a1", d(data), tipo, bd(valor), qtd?.let(::bd), preco?.let(::bd), criadoEm = Instant.ofEpochSecond(seq)).build()

fun assertMoney(expected: String, actual: BigDecimal) = assertEquals(bd(expected), actual.money())
