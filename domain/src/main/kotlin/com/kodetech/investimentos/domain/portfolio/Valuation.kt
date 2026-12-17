package com.kodetech.investimentos.domain.portfolio

import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.assets.ValuationMethod
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.money.HUNDRED
import com.kodetech.investimentos.domain.money.MC
import com.kodetech.investimentos.domain.valuation.Curve
import com.kodetech.investimentos.domain.valuation.DatedSeries
import com.kodetech.investimentos.domain.valuation.FLAT_CURVE
import com.kodetech.investimentos.domain.valuation.FundValuationRule
import com.kodetech.investimentos.domain.valuation.IpcaMaisCurve
import com.kodetech.investimentos.domain.valuation.LotEngine
import com.kodetech.investimentos.domain.valuation.PosFixadoCurve
import com.kodetech.investimentos.domain.valuation.PoupancaCurve
import com.kodetech.investimentos.domain.valuation.PrefixadoCurve
import com.kodetech.investimentos.domain.valuation.VariableIncome
import com.kodetech.investimentos.domain.valuation.WithdrawalOrder
import com.kodetech.investimentos.domain.yield.monthlyYield
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Everything cached from the market (INV-BR-34), keyed the way the sources publish it. */
data class MarketData(
    /** Closes per quote symbol (B3 ticker or "BTC-BRL"). */
    val closes: Map<String, DatedSeries> = emptyMap(),
    val cdi: DatedSeries = EMPTY,
    val selic: DatedSeries = EMPTY,
    /** SGS 433 keyed by the first day of the month. */
    val ipca: DatedSeries = EMPTY,
    /** SGS 195 keyed by the anniversary that receives it. */
    val poupanca: DatedSeries = EMPTY,
    /** Fund quotas by CNPJ digits. */
    val quotas: Map<String, DatedSeries> = emptyMap(),
) {
    companion object { val EMPTY = DatedSeries(emptyMap()) }
}

/** INV-BR-22: change between the last two stored sessions. */
data class SessionChange(val date: LocalDate, val pct: BigDecimal, val value: BigDecimal, val suspicious: Boolean)

/** INV-BR-36: a price move in R$ per unit and %. */
data class PriceMove(val value: BigDecimal, val pct: BigDecimal)

/** One asset valued at a date: the numbers every card and the detail show (INV-RF09). */
data class AssetValuation(
    val asset: Asset,
    val valor: BigDecimal,
    val custo: BigDecimal,
    val proventos: BigDecimal,
    val realizado: BigDecimal,
    val custoBaixado: BigDecimal,
    /** Units held (shares, quotas, coins); null for curve/manual assets. */
    val qtd: BigDecimal?,
    val precoMedio: BigDecimal?,
    /** Price or quota used and its date; null date = taken from the last entry ("sem cotação", INV-BR-10). */
    val preco: BigDecimal?,
    val precoData: LocalDate?,
    /** Value from a curve with a not-yet-published rate, or a fund quota fallback. */
    val estimado: Boolean,
    /** No market data at all: value falls back to cost / last entry price. */
    val semDados: Boolean,
    val ajustadoEm: LocalDate?,
    val session: SessionChange?,
    val open: Boolean,
) {
    val resultado: BigDecimal get() = valor - custo + proventos + realizado
    /** INV-BR-21: over cost plus cost written off by sales when there were sales. */
    val resultadoPct: BigDecimal?
        get() {
            val base = if (custoBaixado.signum() > 0) custo + custoBaixado else custo
            return if (base.signum() == 0) null else resultado.divide(base, MC).multiply(HUNDRED)
        }
    val isVariableIncome get() = asset.method == ValuationMethod.MARKET_QUOTE
}

/** Values assets from their entries and the cached market data (§10.4, §10.5). */
class Valuator(private val cal: BusinessCalendar, private val md: MarketData) {

    private fun pct(taxa: BigDecimal?) = (taxa ?: BigDecimal.ZERO).divide(HUNDRED, MC)

    /** One curve per asset, so its running totals are reused by every lot, date and screen. */
    private val curves = java.util.concurrent.ConcurrentHashMap<Asset, Curve>()

    fun curve(a: Asset): Curve = curves.computeIfAbsent(a, ::newCurve)

    private fun newCurve(a: Asset): Curve = when (a.method) {
        ValuationMethod.SAVINGS_RULE -> PoupancaCurve(md.poupanca)
        ValuationMethod.MANUAL -> FLAT_CURVE
        else -> when (a.indexador) {
            Indexador.CDI -> PosFixadoCurve(cal, md.cdi, pct(a.taxa ?: HUNDRED))
            Indexador.SELIC -> PosFixadoCurve(cal, md.selic, BigDecimal.ONE, pct(a.taxa))
            Indexador.IPCA -> IpcaMaisCurve(cal, md.ipca, pct(a.taxa))
            Indexador.PRE -> PrefixadoCurve(cal, pct(a.taxa))
            null -> FLAT_CURVE
        }
    }

    private fun engine(a: Asset) =
        // INV-BR-31 / [INV-OQ-16]: savings withdrawals take the newest deposits first
        LotEngine(curve(a), if (a.method == ValuationMethod.SAVINGS_RULE) WithdrawalOrder.NEWEST_FIRST else WithdrawalOrder.PROPORTIONAL)

    fun value(a: Asset, entries: List<Entry>, at: LocalDate): AssetValuation = when (a.method) {
        ValuationMethod.MARKET_QUOTE -> market(a, entries, at)
        ValuationMethod.CVM_QUOTA -> fund(a, entries, at)
        else -> lots(a, entries, at)
    }

    /** End-of-day value only, for monthly yields (INV-BR-34). */
    fun valueAt(a: Asset, entries: List<Entry>, at: LocalDate): BigDecimal = value(a, entries.filter { !it.data.isAfter(at) }, at).valor

    private fun market(a: Asset, entries: List<Entry>, at: LocalDate): AssetValuation {
        val upTo = entries.filter { !it.data.isAfter(at) }
        val p = VariableIncome.position(upTo)
        val closes = a.quoteSymbol?.let { md.closes[it] } ?: MarketData.EMPTY
        val price = VariableIncome.currentPrice(closes, at, upTo)
        val valor = price?.let { VariableIncome.valorAtual(p, it.value) } ?: p.custo
        val session = closes.at(at)?.let { last ->
            closes.previousBefore(last.date)?.let { prev ->
                val pct = VariableIncome.sessionChangePct(last.value, prev.value)
                SessionChange(last.date, pct, VariableIncome.sessionChangeValue(valor, pct), VariableIncome.isSuspiciousJump(last.value, prev.value))
            }
        }
        return AssetValuation(
            a, valor, p.custo, p.proventos, p.realizado, p.custoBaixado, p.qtd, p.precoMedio,
            price?.value, price?.date, estimado = false, semDados = price == null || price.semCotacao, ajustadoEm = null,
            session = session, open = p.qtd.signum() > 0,
        )
    }

    private fun fund(a: Asset, entries: List<Entry>, at: LocalDate): AssetValuation {
        val quotas = md.quotas[a.codigo] ?: MarketData.EMPTY
        val f = FundValuationRule.valueAt(entries, quotas, at)
        val q = quotas.at(at)
        return AssetValuation(
            a, f.valor, f.custo, f.proventos, f.realizado, f.custoBaixado, f.cotas,
            if (f.cotas.signum() == 0) null else f.custo.divide(f.cotas, MC),
            q?.value, q?.date, estimado = false, semDados = q == null, ajustadoEm = null, session = null,
            open = f.cotas.signum() > 0 || (q == null && f.custo.signum() > 0),
        )
    }

    private fun lots(a: Asset, entries: List<Entry>, at: LocalDate): AssetValuation {
        val v = engine(a).valueAt(entries, at)
        return AssetValuation(
            a, v.valor, v.state.custo, v.state.proventos, v.state.realizado, v.state.custoBaixado, null, null, null, null,
            estimado = v.estimado, semDados = v.semDados, ajustadoEm = v.state.ajustadoEm, session = null,
            // INV-BR-18: zeroed after the last withdrawal → leaves the list
            open = v.state.lots.isNotEmpty() && v.valor.signum() > 0,
        )
    }

    /** INV-BR-36: in the month (last close of the previous month → last close) and since purchase (average price → last close). */
    fun monthMove(a: Asset, at: LocalDate): PriceMove? {
        val closes = a.quoteSymbol?.let { md.closes[it] } ?: return null
        val last = closes.at(at) ?: return null
        val prevMonth = closes.at(YearMonth.from(at).atDay(1).minusDays(1)) ?: return null
        return move(prevMonth.value, last.value)
    }

    /** Stored closes of [symbol], oldest first (§10.10 Cotação). */
    fun closes(symbol: String): List<Pair<LocalDate, BigDecimal>> = md.closes[symbol]?.entries().orEmpty()

    fun sincePurchase(v: AssetValuation): PriceMove? {
        val pm = v.precoMedio ?: return null
        val p = v.preco ?: return null
        return if (pm.signum() == 0) null else move(pm, p)
    }

    private fun move(from: BigDecimal, to: BigDecimal) =
        PriceMove(to - from, (to.divide(from, MC) - BigDecimal.ONE).multiply(HUNDRED))
}

/** §10.8 Carteira indicators. */
data class PortfolioSummary(
    val patrimonio: BigDecimal,
    val investido: BigDecimal,
    val resultado: BigDecimal,
    val resultadoPct: BigDecimal?,
    val rendeuNoMes: BigDecimal,
    val rendeuNoMesPct: BigDecimal?,
    val proventosMes: BigDecimal,
    val proventos12m: BigDecimal,
    /** Sum of the last session's change of variable income, and its %; null when no session change exists. */
    val bolsaValor: BigDecimal?,
    val bolsaPct: BigDecimal?,
    val bolsaData: LocalDate?,
    /** Share of patrimônio per class, in %, largest first. */
    val alocacao: List<Pair<AssetClass, BigDecimal>>,
    /** INV-BR-45: variable-income result is negative. */
    val bolsaNegativa: Boolean,
    val estimado: Boolean,
)

fun summarize(
    valuations: List<AssetValuation>,
    entriesByAsset: Map<String, List<Entry>>,
    valuator: Valuator,
    today: LocalDate,
): PortfolioSummary {
    val open = valuations.filter { it.open }
    fun sum(f: (AssetValuation) -> BigDecimal) = open.fold(BigDecimal.ZERO) { acc, v -> acc + f(v) }
    val patrimonio = sum { it.valor }
    val investido = sum { it.custo }
    // resultado of every asset ever held (closed ones keep their realized result)
    val resultado = valuations.fold(BigDecimal.ZERO) { acc, v -> acc + v.resultado }
    val month = YearMonth.from(today)
    val yields = valuations.map { v ->
        val es = entriesByAsset[v.asset.id].orEmpty()
        monthlyYield(es, month, today) { d -> valuator.valueAt(v.asset, es, d) }
    }
    val rendeu = yields.fold(BigDecimal.ZERO) { a, y -> a + y.rendimento }
    val base = yields.fold(BigDecimal.ZERO) { a, y -> a + y.base }
    val allEntries = entriesByAsset.values.flatten().filter { it.tipo == EntryType.PROVENTO && !it.data.isAfter(today) }
    val provMes = allEntries.filter { YearMonth.from(it.data) == month }.fold(BigDecimal.ZERO) { a, e -> a + e.valor }
    val prov12 = allEntries.filter { it.data.isAfter(today.minusMonths(12)) }.fold(BigDecimal.ZERO) { a, e -> a + e.valor }
    // "Bolsa": B3-listed assets only (crypto is variable income but has no session)
    val ri = open.filter { it.asset.classe.isB3Listed }
    val sessions = ri.mapNotNull { it.session }
    val bolsaValor = if (sessions.isEmpty()) null else sessions.fold(BigDecimal.ZERO) { a, s -> a + s.value }
    val riValor = ri.fold(BigDecimal.ZERO) { a, v -> a + v.valor }
    val bolsaPct = bolsaValor?.let { bv -> (riValor - bv).takeIf { it.signum() != 0 }?.let { bv.divide(it, MC).multiply(HUNDRED) } }
    val alocacao = if (patrimonio.signum() == 0) emptyList() else open.groupBy { it.asset.classe }
        .map { (c, vs) -> c to vs.fold(BigDecimal.ZERO) { a, v -> a + v.valor }.divide(patrimonio, MC).multiply(HUNDRED) }
        .sortedByDescending { it.second }
    val riResultado = valuations.filter { it.isVariableIncome }.fold(BigDecimal.ZERO) { a, v -> a + v.resultado }
    // INV-BR-21 for the whole portfolio: the result includes closed and partly sold positions, so their written-off
    // cost belongs in the base too (otherwise R$ 2.000 earned on a sale over a R$ 1.000 CDB reads as +200%)
    val base0 = investido + valuations.fold(BigDecimal.ZERO) { acc, v -> acc + v.custoBaixado }
    return PortfolioSummary(
        patrimonio, investido, resultado,
        if (base0.signum() == 0) null else resultado.divide(base0, MC).multiply(HUNDRED),
        rendeu, if (base.signum() == 0) null else rendeu.divide(base, MC).multiply(HUNDRED),
        provMes, prov12, bolsaValor, bolsaPct, sessions.maxOfOrNull { it.date }, alocacao,
        bolsaNegativa = riResultado.signum() < 0,
        estimado = open.any { it.estimado || !it.isVariableIncome },
    )
}
