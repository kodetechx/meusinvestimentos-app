package com.kodetech.investimentos

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.importacao.B3FormatException
import com.kodetech.investimentos.importacao.B3Importer
import com.kodetech.investimentos.importacao.B3Negociacao
import com.kodetech.investimentos.importacao.B3Trade
import com.kodetech.investimentos.importacao.readAtMost
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.entries.Entry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Importar da B3: the Área do Investidor "Negociação" .xlsx, read on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class B3ImportTest {
    private val header = listOf(
        "Data do Negócio", "Tipo de Movimentação", "Mercado", "Prazo/Vencimento", "Instituição",
        "Código de Negociação", "Quantidade", "Preço", "Valor",
    )

    /** A cell: a String is a shared string, a Number a numeric cell, "~text" an inline string. */
    private fun xlsx(rows: List<List<Any?>>): ByteArray {
        val shared = rows.flatten().filterIsInstance<String>().filter { !it.startsWith("~") }.distinct()
        fun col(i: Int) = ('A' + i).toString()
        val sheet = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            rows.forEachIndexed { r, cells ->
                append("""<row r="${r + 1}">""")
                cells.forEachIndexed { c, v ->
                    val ref = "${col(c)}${r + 1}"
                    when {
                        v == null -> {}
                        v is Number -> append("""<c r="$ref"><v>$v</v></c>""")
                        (v as String).startsWith("~") -> append("""<c r="$ref" t="inlineStr"><is><t>${v.drop(1)}</t></is></c>""")
                        else -> append("""<c r="$ref" t="s"><v>${shared.indexOf(v)}</v></c>""")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val sst = shared.joinToString("", """<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""", "</sst>") {
            "<si><t>${it.replace("&", "&amp;")}</t></si>"
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("xl/sharedStrings.xml")); z.write(sst.toByteArray())
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml")); z.write(sheet.toByteArray())
        }
        return out.toByteArray()
    }

    private val extract = xlsx(listOf(
        listOf("~Negociação"),
        header,
        listOf("02/12/2026", "Compra", "Mercado à Vista", "-", "SANTANDER CCVM S/A", "PETR4", 100, 30.5, 3050),
        listOf("03/12/2026", "Venda", "Mercado Fracionário", "-", "SANTANDER CCVM S/A", "PETR4F", 10, "~32,10", 321),
        listOf(46000, "Compra", "Mercado à Vista", "-", "SANTANDER CCVM S/A", "KNRI11", 5, 150, 750), // Excel date serial 46000 = 09/12/2025
        listOf("04/12/2026", "Compra", "Opção de Compra", "18/12/2026", "SANTANDER CCVM S/A", "PETRL320", 100, 0.5, 50),
        listOf("04/12/2026", "Venda", "Mercado à Vista", "-", "SANTANDER CCVM S/A", "VALE3", 10, 60, 600),
        listOf(null, null, null, null, null, null, null, null, null),
    ))

    @Test fun `reads spot buys and sells, folds fractional tickers, skips options`() {
        val x = B3Negociacao.read(extract.inputStream())
        assertEquals(1, x.ignored)
        assertEquals(
            listOf(
                B3Trade(LocalDate.of(2026, 12, 2), EntryType.COMPRA, "PETR4", BigDecimal("100"), BigDecimal("30.5")),
                B3Trade(LocalDate.of(2026, 12, 3), EntryType.VENDA, "PETR4", BigDecimal("10"), BigDecimal("32.10")),
                B3Trade(LocalDate.of(2025, 12, 9), EntryType.COMPRA, "KNRI11", BigDecimal("5"), BigDecimal("150")),
                B3Trade(LocalDate.of(2026, 12, 4), EntryType.VENDA, "VALE3", BigDecimal("10"), BigDecimal("60")),
            ),
            x.trades,
        )
    }

    @Test fun `anything that is not the B3 extract is refused`() {
        assertFailsWith<B3FormatException> { B3Negociacao.read("not a spreadsheet".byteInputStream()) }
        assertFailsWith<B3FormatException> { B3Negociacao.read(xlsx(listOf(listOf("Data", "Ativo"), listOf("01/12/2026", "PETR4"))).inputStream()) }
    }

    @Test fun `class from the ticker, 11 is asked`() {
        assertEquals(AssetClass.ACOES, B3Negociacao.guessClass("PETR4"))
        assertEquals(AssetClass.BDR, B3Negociacao.guessClass("AAPL34"))
        assertEquals(null, B3Negociacao.guessClass("KNRI11"))
    }

    @Test fun `importing twice adds nothing, and a sale without its buy is refused`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        val importer = B3Importer(app.portfolio)
        val x = B3Negociacao.read(extract.inputStream())
        val p = importer.preview(x)
        assertEquals(listOf("KNRI11"), p.ask)
        assertEquals(2 to 2, p.compras to p.vendas)
        val classes = p.known + ("KNRI11" to AssetClass.FII)

        val first = importer.import(x, classes, "Importado da B3")
        assertEquals(3, first.imported)
        assertEquals(listOf("VALE3"), first.refused)
        val entries = app.portfolio.entries.first()
        assertEquals(3, entries.size)
        assertTrue(entries.all { it.notes == "Importado da B3" && it.id.startsWith("b3-") })
        assertEquals(0, BigDecimal("3050").compareTo(entries.single { it.tipo == EntryType.COMPRA && it.quantidade!!.compareTo(BigDecimal(100)) == 0 }.valor))
        assertEquals(setOf("PETR4" to AssetClass.ACOES, "KNRI11" to AssetClass.FII), app.portfolio.assets.first().map { it.codigo to it.classe }.toSet())

        val again = importer.import(x, classes, "Importado da B3")
        assertEquals(0, again.imported)
        assertEquals(3, again.existing)
        assertEquals(3, app.portfolio.entries.first().size)
    }

    @Test fun `a hand-typed buy covers one trade only, not every trade of that quantity on the day`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        val day = LocalDate.of(2026, 12, 2)
        val petr = Asset("p", AssetClass.ACOES, "PETR4", "PETR4")
        app.portfolio.save(petr, Entry("hand", "p", day, EntryType.COMPRA, BigDecimal("3000"), BigDecimal("100"), BigDecimal("30")))
        val x = B3Negociacao.read(xlsx(listOf(
            header,
            listOf("02/12/2026", "Compra", "Mercado à Vista", "-", "SANTANDER CCVM S/A", "PETR4", 100, 30, 3000),
            listOf("02/12/2026", "Compra", "Mercado à Vista", "-", "SANTANDER CCVM S/A", "PETR4", 100, 31, 3100),
        )).inputStream())
        val r = B3Importer(app.portfolio).import(x, mapOf("PETR4" to AssetClass.ACOES), "Importado da B3")
        assertEquals(1 to 1, r.imported to r.existing)
        assertEquals(BigDecimal("200"), app.portfolio.entries.first().sumOf { it.quantidade!! }.stripTrailingZeros().let { BigDecimal(it.toPlainString()) })
        // and importing again still adds nothing
        assertEquals(0, B3Importer(app.portfolio).import(x, mapOf("PETR4" to AssetClass.ACOES), "Importado da B3").imported)
    }

    @Test fun `reading stops at the limit`() {
        assertEquals(5, ByteArray(5).inputStream().readAtMost(5)?.size)
        assertEquals(null, ByteArray(6).inputStream().readAtMost(5))
    }
}
