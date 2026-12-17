package com.kodetech.investimentos.dev

import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.backup.BackupContent
import com.kodetech.investimentos.data.db.FundQuotaEntity
import com.kodetech.investimentos.data.db.IndicatorHistoryEntity
import com.kodetech.investimentos.data.db.PriceHistoryEntity
import com.kodetech.investimentos.data.market.Indicator
import com.kodetech.investimentos.data.toEntity
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.IncomeProfile
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.assets.normalizeCnpj
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.ProventoKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import kotlin.random.Random

/**
 * §14.3 `dev` seed: 18 fictional assets over every class, 24 months of entries and synthetic market history.
 * Only in debug builds (src/debug); release has a stub with [available] = false. Same [today] → same data.
 */
object DemoSeed {
    const val available = true

    private val cal = BusinessCalendar()
    private fun bd(s: String) = BigDecimal(s)
    private fun money(v: BigDecimal) = v.setScale(2, RoundingMode.HALF_EVEN)

    /** Fictional CNPJ from 12 base digits, with valid check digits. */
    private fun cnpj(base: String) = (0..99).firstNotNullOf { normalizeCnpj(base + it.toString().padStart(2, '0')) }

    private val FUNDO_RF = cnpj("112223330001")
    private val FUNDO_MM = cnpj("445556660001")

    val assets = listOf(
        Asset("d-petr4", AssetClass.ACOES, "PETR4", "PETR4"),
        Asset("d-itub4", AssetClass.ACOES, "ITUB4", "ITUB4"),
        Asset("d-knri11", AssetClass.FII, "KNRI11", "KNRI11"),
        Asset("d-hglg11", AssetClass.FII, "HGLG11", "HGLG11"),
        Asset("d-mxrf11", AssetClass.FII, "MXRF11", "MXRF11"),
        Asset("d-bova11", AssetClass.ETF, "BOVA11", "BOVA11"),
        Asset("d-aapl34", AssetClass.BDR, "AAPL34", "AAPL34"),
        Asset("d-selic31", AssetClass.TESOURO, "Tesouro Selic 2031", "TESOUROSELIC2031", Indexador.SELIC, null, LocalDate.of(2031, 3, 1)),
        Asset("d-ipca35", AssetClass.TESOURO, "Tesouro IPCA+ 2035", "TESOUROIPCA+2035", Indexador.IPCA, bd("6.5"), LocalDate.of(2035, 5, 15)),
        Asset("d-cdb110", AssetClass.CDB_LC, "CDB 110% do CDI", "CDB110%DOCDI", Indexador.CDI, bd("110"), LocalDate.of(2028, 6, 1), "Banco Fictício S.A."),
        Asset("d-lci95", AssetClass.LCI_LCA, "LCI 95% do CDI", "LCI95%DOCDI", Indexador.CDI, bd("95"), LocalDate.of(2027, 9, 1), "Banco Exemplo S.A."),
        Asset("d-cdbpre", AssetClass.CDB_LC, "CDB prefixado 12,5%", "CDBPREFIXADO12,5%", Indexador.PRE, bd("12.5"), LocalDate.of(2027, 12, 1), "Banco Fictício S.A."),
        Asset("d-cra", AssetClass.DEBENTURES_CRI_CRA, "CRA Agro Fictício IPCA+ 7%", "CRAAGROFICTICIOIPCA+7%", Indexador.IPCA, bd("7"), LocalDate.of(2030, 10, 15), "Agro Fictícia S.A."),
        Asset("d-poup", AssetClass.POUPANCA, "Poupança", "POUPANCA"),
        Asset("d-fundorf", AssetClass.FUNDO, "Fundo Renda Fixa Exemplo", FUNDO_RF),
        Asset("d-fundomm", AssetClass.FUNDO, "Fundo Multimercado Exemplo", FUNDO_MM),
        Asset("d-btc", AssetClass.CRIPTO, "BTC", "BTC"),
        Asset("d-prev", AssetClass.OUTRO, "Previdência", "PREVIDENCIA", profileOverride = IncomeProfile.RENDE_TODO_DIA),
    )

    /** Starting close in R$, and the symbol asked from the market source. */
    private val listed = mapOf(
        "PETR4" to bd("34.20"), "ITUB4" to bd("31.50"), "KNRI11" to bd("158.00"), "HGLG11" to bd("162.00"),
        "MXRF11" to bd("10.30"), "BOVA11" to bd("118.00"), "AAPL34" to bd("52.00"), "BTC-BRL" to bd("310000.00"),
    )

    fun content(today: LocalDate, now: Instant): BackupContent {
        val start = today.withDayOfMonth(1).minusMonths(23)
        val days = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.toList()
        val sessions = days.filter(cal::isB3Session)
        val business = days.filter(cal::isBusinessDay)

        // random walks in whole cents, fixed seed per symbol
        val closes = listed.mapValues { (sym, p0) ->
            val rnd = Random(sym.hashCode())
            var p = p0
            (if (sym == "BTC-BRL") days else sessions).associateWith {
                p = money(p.multiply(BigDecimal.ONE + BigDecimal.valueOf(rnd.nextLong(-140, 155), 4)))
                p
            }
        }
        val prices = closes.flatMap { (sym, m) -> m.map { (d, c) -> PriceHistoryEntity(sym, if (sym == "BTC-BRL") "MB" else "B3", d, c, now) } }

        val indicators = business.flatMap { d ->
            listOf(IndicatorHistoryEntity(Indicator.CDI_D.code, d, bd("0.050788"), now), IndicatorHistoryEntity(Indicator.SELIC_D.code, d, bd("0.050788"), now))
        } + generateSequence(start.minusMonths(1)) { it.plusMonths(1) }.takeWhile { it <= today.withDayOfMonth(1) }
            .mapIndexed { i, m -> IndicatorHistoryEntity(Indicator.IPCA_M.code, m, bd(listOf("0.42", "0.31", "0.16", "0.38", "0.56", "0.24")[i % 6]), now) } +
            days.map { IndicatorHistoryEntity(Indicator.POUP_195.code, it, bd("0.6717"), now) }

        val quotas = listOf(FUNDO_RF to bd("1.000350"), FUNDO_MM to bd("1.000420")).flatMap { (cnpj, step) ->
            var q = bd("2.10")
            business.map { d -> q = q.multiply(step).setScale(8, RoundingMode.HALF_EVEN); FundQuotaEntity(cnpj, d, q) }
        }
        val quota = quotas.groupBy { it.cnpj }.mapValues { (_, l) -> l.associate { it.date to it.quota } }

        val entries = mutableListOf<Entry>()
        fun add(a: String, d: LocalDate, t: EntryType, v: BigDecimal, q: BigDecimal? = null, p: BigDecimal? = null, k: ProventoKind? = null) =
            entries.add(Entry("d-${entries.size + 1}", a, d, t, money(v), q, p, subtipoProvento = k))
        fun closeOn(sym: String, d: LocalDate) = closes.getValue(sym).filterKeys { !it.isAfter(d) }.maxBy { it.key }.value

        for (m in 0 until 24) {
            val month = start.plusMonths(m.toLong())
            val buyDay = generateSequence(month.plusDays(4)) { it.plusDays(1) }.first(cal::isB3Session)
            if (buyDay.isAfter(today)) break
            // monthly contributions, rotating so the history has a bit of everything
            fun buy(id: String, sym: String, qty: String) { val p = closeOn(sym, buyDay); val q = bd(qty); add(id, buyDay, EntryType.COMPRA, p.multiply(q), q, p) }
            when (m % 3) {
                0 -> { buy("d-petr4", "PETR4", "20"); buy("d-knri11", "KNRI11", "2"); buy("d-mxrf11", "MXRF11", "50") }
                1 -> { buy("d-itub4", "ITUB4", "20"); buy("d-hglg11", "HGLG11", "2"); buy("d-bova11", "BOVA11", "3") }
                else -> { buy("d-aapl34", "AAPL34", "10"); add("d-cdb110", buyDay, EntryType.APLICACAO, bd("1000")) }
            }
            add("d-selic31", buyDay, EntryType.APLICACAO, bd("500"))
            add("d-poup", month.plusDays(9).coerceAtMost(today), EntryType.APLICACAO, bd("200"))
            if (m % 6 == 0) {
                add("d-ipca35", buyDay, EntryType.APLICACAO, bd("1500"))
                val q = quota.getValue(FUNDO_RF).filterKeys { !it.isAfter(buyDay) }.maxBy { it.key }.value
                add("d-fundorf", buyDay, EntryType.APLICACAO, bd("2000"), bd("2000").divide(q, 8, RoundingMode.HALF_EVEN))
                val b = closeOn("BTC-BRL", buyDay); val bq = bd("0.002")
                add("d-btc", buyDay, EntryType.COMPRA, b.multiply(bq), bq, b)
            }
            if (m == 2) {
                add("d-lci95", buyDay, EntryType.APLICACAO, bd("5000"))
                add("d-cdbpre", buyDay, EntryType.APLICACAO, bd("3000"))
                add("d-cra", buyDay, EntryType.APLICACAO, bd("4000"))
                val q = quota.getValue(FUNDO_MM).filterKeys { !it.isAfter(buyDay) }.maxBy { it.key }.value
                add("d-fundomm", buyDay, EntryType.APLICACAO, bd("3000"), bd("3000").divide(q, 8, RoundingMode.HALF_EVEN))
            }
            // Previdência ("Outro"): contributions, and the balance from the statement typed in a few days later
            val deposited = bd("20000").add(BigDecimal.valueOf(500L * m))
            add("d-prev", month.plusDays(9).coerceAtMost(today), EntryType.APLICACAO, if (m == 0) bd("20000") else bd("500"))
            add("d-prev", month.plusDays(19).coerceAtMost(today), EntryType.AJUSTE_SALDO, deposited.multiply(BigDecimal.ONE + BigDecimal.valueOf(45L * m, 4)))
            // income: FIIs every month, PETR4 every quarter
            if (m > 0) {
                val pay = generateSequence(month.plusDays(14)) { it.plusDays(1) }.first(cal::isB3Session)
                if (!pay.isAfter(today)) {
                    val held = { id: String -> entries.filter { it.assetId == id && it.tipo == EntryType.COMPRA && it.data < pay }.sumOf { it.quantidade!! } }
                    listOf("d-knri11" to "1.00", "d-hglg11" to "1.10", "d-mxrf11" to "0.10").forEach { (id, per) ->
                        held(id).takeIf { it.signum() > 0 }?.let { add(id, pay, EntryType.PROVENTO, it.multiply(bd(per)), k = ProventoKind.RENDIMENTO) }
                    }
                    if (m % 3 == 1) held("d-petr4").takeIf { it.signum() > 0 }?.let { add("d-petr4", pay, EntryType.PROVENTO, it.multiply(bd("0.85")), k = ProventoKind.DIVIDENDO) }
                }
            }
        }
        // one sale, so the history has a realized result
        val sale = generateSequence(today.minusMonths(2)) { it.plusDays(1) }.first(cal::isB3Session)
        closeOn("ITUB4", sale).let { p -> add("d-itub4", sale, EntryType.VENDA, p.multiply(bd("10")), bd("10"), p) }

        return BackupContent(now, assets.map { it.toEntity(now) }, entries.map { it.toEntity(now) }, prices, indicators, quotas, Settings())
    }
}
