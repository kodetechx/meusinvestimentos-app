package com.kodetech.investimentos.importacao

import android.util.Xml
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Cupom
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.assets.normalizeTicker
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.ProventoKind
import com.kodetech.investimentos.domain.money.parseDecimalBr
import com.kodetech.investimentos.domain.portfolio.b3QuoteTicker
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.math.BigDecimal
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

/** The whole stream, or null once it passes [limit] bytes (reading stops there, so a huge file cannot fill the memory). */
fun InputStream.readAtMost(limit: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) return out.toByteArray()
        out.write(buf, 0, n)
        if (out.size() > limit) return null
    }
}

/**
 * One row of a B3 extract that becomes an entry. Listed trades (both layouts) carry quantity and price; [valor]
 * is the file's amount (Movimentação) or quantity × price (Negociação). [fixa] is set for Tesouro and bank-issued
 * fixed income (Movimentação only); null means a listed instrument whose class comes from the ticker or the user.
 */
data class B3Trade(
    val data: LocalDate,
    val tipo: EntryType,
    val codigo: String,
    val quantidade: BigDecimal?,
    val preco: BigDecimal?,
    val valor: BigDecimal = quantidade!! * preco!!,
    val fixa: B3RendaFixa? = null,
    val provento: ProventoKind? = null,
)

/** A fixed-income product named in the file; its rate and maturity are asked in the preview (INV-BR-75). */
data class B3RendaFixa(val classe: AssetClass, val nome: String, val indexador: Indexador? = null, val ano: Int? = null, val cupom: Cupom = Cupom.NONE)

enum class B3Layout { NEGOCIACAO, MOVIMENTACAO }

/**
 * INV-BR-74: what was not imported, counted and named. [incompletas]: Negociação rows that are not a spot buy or sell
 * (options, forward, futures) and rows that could not be read; [semValor]: Movimentação rows with "-" where a value is
 * needed; [transferencias]: custody moves between brokers; [outros]: B3 movement name (or unknown product) → rows.
 */
data class B3Extract(
    val trades: List<B3Trade>,
    val incompletas: Int = 0,
    val layout: B3Layout = B3Layout.NEGOCIACAO,
    val transferencias: Int = 0,
    val semValor: Int = 0,
    val outros: Map<String, Int> = emptyMap(),
) {
    val ignored: Int get() = incompletas + transferencias + semValor + outros.values.sum()
}

/** The file is neither B3 extract (or its layout changed): nothing is imported. */
class B3FormatException : Exception()

/**
 * Reads the .xlsx the investor downloads from the Área do Investidor, "Negociação" or "Movimentação" (INV-BR-67),
 * recognized by its header. Only the operation columns are read; the name, CPF, account or institution the file may
 * carry are never kept. Parsed on the phone, without network (LGPD: no data leaves it).
 */
object B3Negociacao {
    private const val MAX_PART = 20L * 1024 * 1024 // a zip bomb is refused instead of filling the memory
    private val BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val EXCEL_EPOCH = LocalDate.of(1899, 12, 30)
    private val TICKER = Regex("^[A-Z]{4}[0-9]{1,2}F?$")

    private enum class Col(val header: String) {
        DATA("data do negocio"), TIPO("tipo de movimentacao"), MERCADO("mercado"),
        CODIGO("codigo de negociacao"), QUANTIDADE("quantidade"), PRECO("preco"),
    }

    private enum class Mov(val header: String) {
        ES("entrada/saida"), DATA("data"), TIPO("movimentacao"), PRODUTO("produto"),
        QUANTIDADE("quantidade"), PRECO("preco unitario"), VALOR("valor da operacao"),
    }

    private data class Cell(val text: String, val numeric: Boolean)

    fun read(input: InputStream): B3Extract {
        var shared: ByteArray? = null
        // only the lowest-numbered sheet is kept: the extract has one, and a file with many cannot fill the memory
        var firstSheet: ByteArray? = null
        var sheetNo = Int.MAX_VALUE
        ZipInputStream(input).use { zip ->
            generateSequence { zip.nextEntry }.forEach { e ->
                val no = Regex("xl/worksheets/sheet(\\d+)\\.xml").matchEntire(e.name)?.groupValues?.get(1)?.toIntOrNull()
                when {
                    e.name == "xl/sharedStrings.xml" -> shared = zip.readCapped()
                    no != null && no < sheetNo -> { firstSheet = zip.readCapped(); sheetNo = no }
                }
            }
        }
        val sheet = firstSheet ?: throw B3FormatException()
        val rows = rows(sheet, shared?.let(::sharedStrings).orEmpty())

        // INV-BR-67: the first header row found decides the layout; columns are found by name, never by position
        for ((i, r) in rows.withIndex()) {
            val names = r.values.map { norm(it.text) }.toSet()
            if (Col.CODIGO.header in names) return readNegociacao(rows, i)
            if (Mov.ES.header in names && Mov.TIPO.header in names && Mov.PRODUTO.header in names) return readMovimentacao(rows, i)
        }
        throw B3FormatException()
    }

    private fun readNegociacao(rows: List<Map<Int, Cell>>, headerAt: Int): B3Extract {
        val cols = rows[headerAt].entries.associate { (i, c) -> norm(c.text) to i }
        val at = Col.entries.associateWith { cols[it.header] }
        if (Col.entries.any { it != Col.MERCADO && at[it] == null }) throw B3FormatException()

        val trades = mutableListOf<B3Trade>()
        var ignored = 0
        for (r in rows.drop(headerAt + 1)) {
            fun cell(c: Col) = at[c]?.let(r::get)
            val codigo = cell(Col.CODIGO)?.text?.let(::normalizeTicker).orEmpty()
            if (codigo.isEmpty()) continue // blank or total line
            val tipo = when (cell(Col.TIPO)?.text?.let(::norm)) { "compra" -> EntryType.COMPRA; "venda" -> EntryType.VENDA; else -> null }
            val mercado = cell(Col.MERCADO)?.text?.let(::norm).orEmpty()
            val spot = mercado.isEmpty() || "vista" in mercado || "fracionario" in mercado
            val data = cell(Col.DATA)?.let(::date)
            val qtd = cell(Col.QUANTIDADE)?.let(::number)
            val preco = cell(Col.PRECO)?.let(::number)
            if (tipo == null || !spot || data == null || qtd == null || qtd.signum() <= 0 || preco == null || preco.signum() <= 0) {
                ignored++
                continue
            }
            trades += B3Trade(data, tipo, b3QuoteTicker(codigo), qtd, preco)
        }
        if (trades.isEmpty() && ignored == 0) throw B3FormatException()
        return B3Extract(trades, ignored)
    }

    /** INV-BR-68/-70: only the movement names seen in a real B3 file are mapped (INV-R16); the rest is counted. */
    private fun readMovimentacao(rows: List<Map<Int, Cell>>, headerAt: Int): B3Extract {
        val cols = rows[headerAt].entries.associate { (i, c) -> norm(c.text) to i }
        val at = Mov.entries.associateWith { cols[it.header] ?: throw B3FormatException() }

        val trades = mutableListOf<B3Trade>()
        var incompletas = 0
        var transferencias = 0
        var semValor = 0
        val outros = linkedMapOf<String, Int>()
        var seen = 0
        for (r in rows.drop(headerAt + 1)) {
            fun cell(c: Mov) = r[at.getValue(c)]
            val movText = cell(Mov.TIPO)?.text?.trim().orEmpty()
            val prodText = cell(Mov.PRODUTO)?.text?.trim().orEmpty()
            if (movText.isEmpty() && prodText.isEmpty()) continue // blank or total line
            seen++
            val mov = norm(movText)
            if (mov.startsWith("transferencia") && mov != "transferencia - liquidacao") { transferencias++; continue }
            val credito = when (cell(Mov.ES)?.text?.let(::norm)) { "credito" -> true; "debito" -> false; else -> null }
            val product = product(prodText)
            val fixa = product?.second
            val tesouro = fixa?.classe == AssetClass.TESOURO
            val tipo = when {
                product == null -> null
                mov == "transferencia - liquidacao" && fixa == null -> when (credito) { true -> EntryType.COMPRA; false -> EntryType.VENDA; null -> null }
                mov == "compra" && tesouro && credito == true -> EntryType.APLICACAO
                mov == "venda" && tesouro && credito == false -> EntryType.RESGATE
                mov == "aplicacao" && fixa != null && !tesouro && credito == true -> EntryType.APLICACAO
                mov == "rendimento" && fixa == null && credito == true -> EntryType.PROVENTO
                else -> null
            }
            if (tipo == null) { outros.merge(if (product == null) prodText else movText, 1, Int::plus); continue }
            val data = cell(Mov.DATA)?.let(::date)
            if (data == null) { incompletas++; continue }
            val valor = cell(Mov.VALOR)?.let(::amount)
            val qtd = cell(Mov.QUANTIDADE)?.let(::amount)
            val preco = cell(Mov.PRECO)?.let(::amount)
            val withUnits = fixa == null && tipo != EntryType.PROVENTO || tesouro // trades and Tesouro keep quantity and price
            if (valor == null || withUnits && (qtd == null || preco == null)) { semValor++; continue }
            trades += B3Trade(
                data, tipo, product!!.first, if (withUnits) qtd else null, if (withUnits) preco else null, valor, fixa,
                if (tipo == EntryType.PROVENTO) ProventoKind.RENDIMENTO else null,
            )
        }
        if (seen == 0) throw B3FormatException()
        return B3Extract(trades, incompletas, B3Layout.MOVIMENTACAO, transferencias, semValor, outros)
    }

    /** INV-BR-69: "Produto" → (code, fixed-income description or null for a listed instrument); null when unknown. */
    fun product(text: String): Pair<String, B3RendaFixa?>? {
        val head = normalizeTicker(text.substringBefore(" - "))
        if (TICKER.matches(head)) return b3QuoteTicker(head) to null
        val n = norm(text)
        if (n.startsWith("tesouro ")) {
            val indexador = when {
                "selic" in n -> Indexador.SELIC
                "ipca" in n || "renda+" in n || "educa+" in n -> Indexador.IPCA
                "prefixado" in n -> Indexador.PRE
                else -> return null
            }
            val ano = Regex("\\b(\\d{4})\\b").find(n)?.groupValues?.get(1)?.toInt()
            val cupom = if ("juros semestrais" in n) Cupom.SEMIANNUAL else Cupom.NONE
            // same code the manual form gives a Tesouro title, so an asset typed by hand is found
            return normalizeTicker(text) to B3RendaFixa(AssetClass.TESOURO, text.trim(), indexador, ano, cupom)
        }
        if (" - " !in text) return null
        val classe = when (head) {
            "CDB", "LC" -> AssetClass.CDB_LC
            "LCI", "LCA" -> AssetClass.LCI_LCA
            "CRI", "CRA", "DEB", "DEBENTURE" -> AssetClass.DEBENTURES_CRI_CRA
            else -> return null
        }
        val code = normalizeTicker(text.substringAfter(" - "))
        return if (code.isEmpty()) null else code to B3RendaFixa(classe, code)
    }

    /** Class from the ticker's suffix; null for "11" (FII, ETF or unit: the user says which). */
    fun guessClass(codigo: String): AssetClass? = when {
        Regex("^[A-Z]{4}3[2-5]$").matches(codigo) -> AssetClass.BDR
        Regex("^[A-Z]{4}[3-8]$").matches(codigo) -> AssetClass.ACOES
        else -> null
    }

    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").trim().lowercase()

    // numeric cells hold "1234.5" (a binary double like "0.080000000000000002" is cut to its shortest form);
    // text cells are pt-BR ("1.234,50", "R$ 30,50")
    private fun number(c: Cell): BigDecimal? =
        if (c.numeric) c.text.toBigDecimalOrNull()?.let { if (it.scale() > 10) it.toDouble().toBigDecimal() else it } else parseDecimalBr(c.text)

    /** INV-BR-68: "-" or blank is no value, never zero. */
    private fun amount(c: Cell): BigDecimal? = if (c.text.trim() == "-") null else number(c)

    private fun date(c: Cell): LocalDate? =
        if (c.numeric) c.text.toBigDecimalOrNull()?.toLong()?.let(EXCEL_EPOCH::plusDays)
        else runCatching { LocalDate.parse(c.text.trim(), BR_DATE) }.getOrNull()

    private fun ZipInputStream.readCapped(): ByteArray = readAtMost(MAX_PART) ?: throw B3FormatException()

    private fun parser(bytes: ByteArray): XmlPullParser =
        Xml.newPullParser().apply { setInput(bytes.inputStream(), null) } // DOCTYPE is not processed: no external entities

    private fun sharedStrings(bytes: ByteArray): List<String> {
        val p = parser(bytes)
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inT = false
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) { "si" -> sb.clear(); "t" -> inT = true }
            XmlPullParser.TEXT -> if (inT) sb.append(p.text)
            XmlPullParser.END_TAG -> when (p.name) { "t" -> inT = false; "si" -> out += sb.toString() }
        }
        return out
    }

    /** Row → (column index → cell), in sheet order. */
    private fun rows(bytes: ByteArray, shared: List<String>): List<Map<Int, Cell>> {
        val p = parser(bytes)
        val rows = mutableListOf<Map<Int, Cell>>()
        var row = mutableMapOf<Int, Cell>()
        var col = 0
        var type: String? = null
        val sb = StringBuilder()
        var inValue = false
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) {
                "row" -> { row = mutableMapOf(); col = 0 }
                "c" -> {
                    col = p.getAttributeValue(null, "r")?.let(::columnIndex) ?: (col + 1)
                    type = p.getAttributeValue(null, "t")
                    sb.clear()
                }
                "v", "t" -> inValue = true
            }
            XmlPullParser.TEXT -> if (inValue) sb.append(p.text)
            XmlPullParser.END_TAG -> when (p.name) {
                "v", "t" -> inValue = false
                "c" -> {
                    val raw = sb.toString()
                    row[col] = when (type) {
                        "s" -> Cell(raw.trim().toIntOrNull()?.let(shared::getOrNull).orEmpty(), numeric = false)
                        "str", "inlineStr", "b", "e" -> Cell(raw, numeric = false)
                        else -> Cell(raw, numeric = raw.isNotBlank())
                    }
                }
                "row" -> rows += row
            }
        }
        return rows
    }

    /** "C12" → 3 (1-based). */
    private fun columnIndex(ref: String): Int = ref.takeWhile(Char::isLetter).fold(0) { acc, ch -> acc * 26 + (ch.uppercaseChar() - 'A' + 1) }
}
