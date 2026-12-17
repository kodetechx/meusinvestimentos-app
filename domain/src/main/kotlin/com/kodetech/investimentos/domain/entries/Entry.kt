package com.kodetech.investimentos.domain.entries

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

enum class EntryType { COMPRA, VENDA, APLICACAO, RESGATE, PROVENTO, AJUSTE_SALDO, EVENTO }
enum class ProventoKind { DIVIDENDO, JCP, RENDIMENTO, JUROS, AMORTIZACAO }
enum class EventKind { DESDOBRAMENTO, GRUPAMENTO, BONIFICACAO }
enum class Origem { MANUAL, IMPORTADO }

/**
 * §8 Lançamento. [valor] is the total in R$ (gross for COMPRA/VENDA: quantidade × preço);
 * for AJUSTE_SALDO it is the balance; for EVENTO/BONIFICACAO the cost of the shares received (may be 0).
 * [fator] multiplies the quantity for DESDOBRAMENTO/GRUPAMENTO (1 → 10 is 10; 10 → 1 is 0.1).
 */
data class Entry(
    val id: String,
    val assetId: String,
    val data: LocalDate,
    val tipo: EntryType,
    val valor: BigDecimal,
    val quantidade: BigDecimal? = null,
    val preco: BigDecimal? = null,
    val custos: BigDecimal? = null,
    val subtipoProvento: ProventoKind? = null,
    val subtipoEvento: EventKind? = null,
    val fator: BigDecimal? = null,
    val notes: String? = null,
    val origem: Origem = Origem.MANUAL,
    val criadoEm: Instant = Instant.EPOCH,
)

/** Date order, then creation order within a day (§8). */
fun List<Entry>.chronological(): List<Entry> = sortedWith(compareBy<Entry>({ it.data }, { it.criadoEm }))

fun List<Entry>.upTo(date: LocalDate): List<Entry> = filter { !it.data.isAfter(date) }.chronological()
