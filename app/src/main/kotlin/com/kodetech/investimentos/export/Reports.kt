package com.kodetech.investimentos.export

import android.content.Context
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.chronological
import com.kodetech.investimentos.domain.money.formatBrl
import com.kodetech.investimentos.domain.money.formatBrlSigned
import com.kodetech.investimentos.domain.money.formatPct
import com.kodetech.investimentos.domain.money.formatPctSigned
import com.kodetech.investimentos.domain.money.formatQuantity
import com.kodetech.investimentos.domain.money.money
import com.kodetech.investimentos.domain.portfolio.EvolutionPoint
import com.kodetech.investimentos.domain.portfolio.EvolutionRange
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.evolution
import com.kodetech.investimentos.domain.portfolio.monthYield
import com.kodetech.investimentos.domain.portfolio.portfolioMonth
import com.kodetech.investimentos.domain.portfolio.summarize
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.label
import com.kodetech.investimentos.ui.rendimentos.monthName
import com.kodetech.investimentos.ui.rendimentos.monthYear
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/** A report as text blocks: rendered to PDF, and readable by tests (INV-T-48-01). */
sealed interface Block {
    data class Heading(val text: String) : Block
    data class Para(val text: String) : Block
    /** [numeric]: columns aligned to the right. */
    data class Table(val header: List<String>, val rows: List<List<String>>, val numeric: Set<Int> = emptySet()) : Block
    data class Chart(val points: List<EvolutionPoint>) : Block
}

data class ReportDoc(val title: String, val period: String, val blocks: List<Block>, val ownerName: String?) {
    /** All text of the report, for tests and accessibility. */
    fun text(): String = (listOf(title, period, ownerName.orEmpty()) + blocks.flatMap { b ->
        when (b) {
            is Block.Heading -> listOf(b.text)
            is Block.Para -> listOf(b.text)
            is Block.Table -> b.header + b.rows.flatten()
            is Block.Chart -> emptyList()
        }
    }).joinToString("\n")
}

/** What every export reads. */
data class ExportInput(
    val assets: List<Asset>,
    val entries: List<Entry>,
    val market: MarketData,
    val today: LocalDate,
    val calendar: BusinessCalendar,
) {
    val byAsset: Map<String, List<Entry>> = entries.groupBy { it.assetId }
    val held: List<Asset> = assets.filter { byAsset.containsKey(it.id) }
    val valuator = Valuator(calendar, market)
    fun name(id: String): String = assets.firstOrNull { it.id == id }?.let(::name).orEmpty()
    // same rule as the Ativos list: tickers for what trades, the name the user typed for everything else
    fun name(a: Asset): String = if (a.classe.isB3Listed || a.classe == com.kodetech.investimentos.domain.assets.AssetClass.CRIPTO) a.codigo else a.nome
}

/** INV-BR-48 / INV-BR-49 content, in pt-BR from string resources (INV-R12). */
class Reports(private val ctx: Context, private val input: ExportInput) {
    // no-arg strings such as "Rendimento %" must not go through the formatter
    private fun s(id: Int, vararg args: Any) = if (args.isEmpty()) ctx.getString(id) else ctx.getString(id, *args)
    private val i get() = input

    // ---------- PDFs ----------

    fun month(m: YearMonth, owner: String?): ReportDoc {
        val end = minOf(m.atEndOfMonth(), i.today)
        val vs = i.held.map { a -> i.valuator.value(a, i.byAsset.getValue(a.id).filter { !it.data.isAfter(end) }, end) }
        val sum = summarize(vs, i.byAsset.mapValues { (_, l) -> l.filter { !it.data.isAfter(end) } }, i.valuator, end)
        val pm = i.valuator.portfolioMonth(i.held, i.byAsset, m, i.today)
        val headline = s(R.string.rend_headline, m.monthName(), pm.pct?.let { s(R.string.rend_headline_pct, formatBrlSigned(pm.rendimento), formatPctSigned(it)) } ?: formatBrlSigned(pm.rendimento))
        val inMonth = i.entries.filter { YearMonth.from(it.data) == m }.chronological()
        val byClass = vs.filter { it.open }.groupBy { it.asset.classe }.mapValues { (_, l) -> l.fold(BigDecimal.ZERO) { a, v -> a + v.valor } }
        return ReportDoc(
            s(R.string.exp_rel_mes), m.monthYear(),
            listOf(
                Block.Heading(headline),
                Block.Table(listOf("", ""), listOf(
                    listOf(s(R.string.pdf_patrimonio_fim), formatBrl(sum.patrimonio)),
                    listOf(s(R.string.ind_investido), formatBrl(sum.investido)),
                    listOf(s(R.string.ind_resultado), formatBrlSigned(sum.resultado) + (sum.resultadoPct?.let { " (" + formatPctSigned(it) + ")" } ?: "")),
                    listOf(s(R.string.rend_valorizacao), formatBrlSigned(pm.valorizacao)),
                    listOf(s(R.string.rend_proventos), formatBrlSigned(pm.proventos)),
                ), setOf(1)),
                Block.Heading(s(R.string.cart_alocacao)),
                Block.Table(listOf(s(R.string.col_classe), "%", s(R.string.col_valor)),
                    sum.alocacao.map { (c, p) -> listOf(s(c.label()), formatPct(p), formatBrl(byClass[c] ?: BigDecimal.ZERO)) }, setOf(1, 2)),
                Block.Heading(s(R.string.pdf_rend_ativo)),
                Block.Table(listOf(s(R.string.col_ativo), s(R.string.col_rendimento), s(R.string.col_rendimento_pct)),
                    pm.assets.map { y -> listOf(i.name(y.asset) + if (y.parcial) " (" + s(R.string.rend_parcial) + ")" else "", formatBrlSigned(y.yield.rendimento), y.yield.pct?.let(::formatPctSigned) ?: "—") }, setOf(1, 2)),
                Block.Heading(s(R.string.pdf_proventos_recebidos)),
                inMonth.filter { it.tipo == EntryType.PROVENTO }.let { ps ->
                    if (ps.isEmpty()) Block.Para(s(R.string.pdf_nenhum))
                    else Block.Table(listOf(s(R.string.col_data), s(R.string.col_ativo), s(R.string.col_valor)), ps.map { listOf(it.data.br(), i.name(it.assetId), formatBrl(it.valor)) }, setOf(2))
                },
                Block.Heading(s(R.string.graf_evolucao)),
                Block.Chart(i.valuator.evolution(i.held, i.byAsset, EvolutionRange.M6, end)),
                Block.Heading(s(R.string.pdf_lancamentos_mes)),
                entriesTable(inMonth),
            ),
            owner?.takeIf { it.isNotBlank() },
        )
    }

    fun year(y: Int, owner: String?): ReportDoc {
        val first = i.entries.minOfOrNull { YearMonth.from(it.data) } ?: YearMonth.from(i.today)
        val months = (1..12).map { YearMonth.of(y, it) }.filter { !it.atDay(1).isAfter(i.today) && !it.isBefore(first) }
        val pms = months.map { i.valuator.portfolioMonth(i.held, i.byAsset, it, i.today) }
        val end = minOf(LocalDate.of(y, 12, 31), i.today)
        val vs = i.held.map { a -> i.valuator.value(a, i.byAsset.getValue(a.id).filter { !it.data.isAfter(end) }, end) }.filter { it.open }
        val provs = i.entries.filter { it.tipo == EntryType.PROVENTO && it.data.year == y }
            .groupBy { YearMonth.from(it.data) to it.assetId }.toSortedMap(compareBy({ it.first }, { i.name(it.second) }))
        return ReportDoc(
            s(R.string.exp_rel_ano), y.toString(),
            listOf(
                Block.Heading(s(R.string.pdf_mes_a_mes)),
                Block.Table(listOf(s(R.string.col_mes), s(R.string.col_rendimento), s(R.string.col_rendimento_pct), s(R.string.col_proventos)),
                    pms.map { pm -> listOf(pm.month.monthYear() + if (pm.parcial) " (" + s(R.string.rend_parcial) + ")" else "", formatBrlSigned(pm.rendimento), pm.pct?.let(::formatPctSigned) ?: "—", formatBrl(pm.proventos)) } +
                        listOf(listOf(s(R.string.pdf_total), formatBrlSigned(pms.fold(BigDecimal.ZERO) { a, p -> a + p.rendimento }), "", formatBrl(pms.fold(BigDecimal.ZERO) { a, p -> a + p.proventos }))),
                    setOf(1, 2, 3)),
                Block.Heading(s(R.string.pdf_proventos_ativo_mes)),
                if (provs.isEmpty()) Block.Para(s(R.string.pdf_nenhum))
                else Block.Table(listOf(s(R.string.col_mes), s(R.string.col_ativo), s(R.string.col_valor)),
                    provs.map { (k, es) -> listOf(k.first.monthYear(), i.name(k.second), formatBrl(es.fold(BigDecimal.ZERO) { a, e -> a + e.valor })) }, setOf(2)),
                Block.Heading(s(R.string.pdf_posicao_fim)),
                Block.Table(listOf(s(R.string.col_ativo), s(R.string.col_custo), s(R.string.col_valor_atual), s(R.string.col_resultado)),
                    vs.map { v -> listOf(i.name(v.asset), formatBrl(v.custo), formatBrl(v.valor), formatBrlSigned(v.resultado)) }, setOf(1, 2, 3)),
            ),
            owner?.takeIf { it.isNotBlank() },
        )
    }

    fun statement(from: LocalDate, to: LocalDate, owner: String?): ReportDoc = ReportDoc(
        s(R.string.exp_extrato), s(R.string.pdf_de_ate, from.br(), to.br()),
        listOf(entriesTable(i.entries.filter { !it.data.isBefore(from) && !it.data.isAfter(to) }.chronological())),
        owner?.takeIf { it.isNotBlank() },
    )

    private fun entriesTable(es: List<Entry>): Block =
        if (es.isEmpty()) Block.Para(s(R.string.pdf_nenhum))
        else Block.Table(
            listOf(s(R.string.col_data), s(R.string.col_ativo), s(R.string.col_tipo), s(R.string.col_quantidade), s(R.string.col_valor)),
            es.map { e ->
                val a = i.assets.firstOrNull { it.id == e.assetId }
                listOf(e.data.br(), i.name(e.assetId), s(e.tipo.label(a?.classe)), e.quantidade?.let(::formatQuantity).orEmpty(), if (e.tipo == EntryType.EVENTO) "" else formatBrl(e.valor))
            },
            setOf(3, 4),
        )

    // ---------- CSV (INV-BR-49) ----------

    fun entriesCsv(): ByteArray = Csv.write(
        listOf(listOf(s(R.string.col_data), s(R.string.col_ativo), s(R.string.campo_nome), s(R.string.col_classe), s(R.string.col_tipo),
            s(R.string.col_quantidade), s(R.string.col_preco), s(R.string.col_valor), s(R.string.col_custos), s(R.string.col_obs))) +
            i.entries.chronological().map { e ->
                val a = i.assets.firstOrNull { it.id == e.assetId }
                listOf(e.data.br(), a?.codigo.orEmpty(), a?.nome.orEmpty(), a?.let { s(it.classe.label()) }.orEmpty(), s(e.tipo.label(a?.classe)),
                    Csv.qty(e.quantidade), Csv.num(e.preco), Csv.money(e.valor), Csv.money(e.custos), e.notes.orEmpty())
            },
    )

    fun positionsCsv(): ByteArray = Csv.write(
        listOf(listOf(s(R.string.col_ativo), s(R.string.campo_nome), s(R.string.col_classe), s(R.string.col_quantidade), s(R.string.col_preco_medio),
            s(R.string.col_custo), s(R.string.col_valor_atual), s(R.string.col_resultado), s(R.string.col_resultado_pct), s(R.string.col_estimado))) +
            i.held.map { a -> i.valuator.value(a, i.byAsset.getValue(a.id), i.today) }.filter { it.open }.map { v ->
                listOf(v.asset.codigo, v.asset.nome, s(v.asset.classe.label()), Csv.qty(v.qtd), Csv.money(v.precoMedio), Csv.money(v.custo), Csv.money(v.valor),
                    Csv.money(v.resultado), Csv.pct(v.resultadoPct), s(if (v.estimado || v.semDados) R.string.sim else R.string.nao))
            },
    )

    fun yieldsCsv(): ByteArray {
        val first = i.entries.minOfOrNull { YearMonth.from(it.data) } ?: YearMonth.from(i.today)
        val months = generateSequence(first) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.from(i.today)) }.toList()
        val rows = months.flatMap { m ->
            i.held.filter { a -> i.byAsset.getValue(a.id).any { !it.data.isAfter(minOf(m.atEndOfMonth(), i.today)) } }.map { a ->
                val y = i.valuator.monthYield(a, i.byAsset.getValue(a.id), m, i.today)
                listOf(m.toString(), i.name(a), Csv.money(y.yield.vIni), Csv.money(y.yield.aportes), Csv.money(y.yield.retiradas), Csv.money(y.yield.proventos),
                    Csv.money(y.yield.vFim), Csv.money(y.yield.rendimento), Csv.pct(y.yield.pct), s(if (y.parcial) R.string.sim else R.string.nao))
            }.filter { r -> r.subList(2, 8).any { it != "0,00" } }
        }
        return Csv.write(listOf(listOf(s(R.string.col_mes), s(R.string.col_ativo), s(R.string.col_valor_inicio), s(R.string.col_aportes), s(R.string.col_retiradas),
            s(R.string.col_proventos), s(R.string.col_valor_fim), s(R.string.col_rendimento), s(R.string.col_rendimento_pct), s(R.string.rend_parcial))) + rows)
    }
}

/** INV-BR-49: UTF-8 with BOM, `;`, decimal comma, dates dd/MM/yyyy — opens correctly in Excel pt-BR. */
object Csv {
    private const val BOM = "\uFEFF"

    fun num(v: BigDecimal?): String = v?.stripTrailingZeros()?.toPlainString()?.replace('.', ',').orEmpty()
    fun money(v: BigDecimal?): String = v?.money()?.toPlainString()?.replace('.', ',').orEmpty()
    fun qty(v: BigDecimal?): String = num(v)
    fun pct(v: BigDecimal?): String = v?.setScale(2, RoundingMode.HALF_EVEN)?.toPlainString()?.replace('.', ',').orEmpty()

    private fun cell(s: String): String =
        if (s.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun write(rows: List<List<String>>): ByteArray =
        (BOM + rows.joinToString("\r\n", postfix = "\r\n") { r -> r.joinToString(";") { cell(it) } }).toByteArray(Charsets.UTF_8)
}
