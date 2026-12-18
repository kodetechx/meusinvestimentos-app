package com.kodetech.investimentos.importacao

import android.util.Xml
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.normalizeTicker
import com.kodetech.investimentos.domain.entries.EntryType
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

/** One buy or sell from the B3 "Negociação" extract (Área do Investidor). Fractional tickers are folded into the base. */
data class B3Trade(val data: LocalDate, val tipo: EntryType, val codigo: String, val quantidade: BigDecimal, val preco: BigDecimal)

/** [ignored]: rows that are not a spot buy or sell (options, forward, futures) or that could not be read. */
data class B3Extract(val trades: List<B3Trade>, val ignored: Int)

/** The file is not the B3 "Negociação" spreadsheet (or its layout changed): nothing is imported. */
class B3FormatException : Exception()

/**
 * Reads the .xlsx the investor downloads from the Área do Investidor. Only the trade columns are read; the name,
 * CPF or account the file may carry are never kept. Parsed on the phone, without network (LGPD: no data leaves it).
 */
object B3Negociacao {
    private const val MAX_PART = 20L * 1024 * 1024 // a zip bomb is refused instead of filling the memory
    private val BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val EXCEL_EPOCH = LocalDate.of(1899, 12, 30)

    private enum class Col(val header: String) {
        DATA("data do negocio"), TIPO("tipo de movimentacao"), MERCADO("mercado"),
        CODIGO("codigo de negociacao"), QUANTIDADE("quantidade"), PRECO("preco"),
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

        val headerAt = rows.indexOfFirst { r -> r.values.any { norm(it.text) == Col.CODIGO.header } }
        if (headerAt < 0) throw B3FormatException()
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

    /** Class from the ticker's suffix; null for "11" (FII, ETF or unit: the user says which). */
    fun guessClass(codigo: String): AssetClass? = when {
        Regex("^[A-Z]{4}3[2-5]$").matches(codigo) -> AssetClass.BDR
        Regex("^[A-Z]{4}[3-8]$").matches(codigo) -> AssetClass.ACOES
        else -> null
    }

    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").trim().lowercase()

    // numeric cells hold "1234.5"; text cells are pt-BR ("1.234,50", "R$ 30,50")
    private fun number(c: Cell): BigDecimal? = if (c.numeric) c.text.toBigDecimalOrNull() else parseDecimalBr(c.text)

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
