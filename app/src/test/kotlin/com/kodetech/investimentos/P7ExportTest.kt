package com.kodetech.investimentos

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.valuation.DatedSeries
import com.kodetech.investimentos.export.Csv
import com.kodetech.investimentos.export.ExportFiles
import com.kodetech.investimentos.export.ExportInput
import com.kodetech.investimentos.export.Reports
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P7ExportTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun d(s: String) = LocalDate.parse(s)
    private fun bd(s: String) = BigDecimal(s)

    private val knri = Asset("k", AssetClass.FII, "Kinea Renda", "KNRI11")
    private val petr = Asset("p", AssetClass.ACOES, "Petrobras PN", "PETR4")
    private val cdb = Asset("c", AssetClass.CDB_LC, "CDB Exemplo", "CDBEXEMPLO", Indexador.CDI, bd("100"), d("2028-01-03"))
    private val input = ExportInput(
        listOf(knri, petr, cdb),
        listOf(
            Entry("1", "k", d("2026-11-03"), EntryType.COMPRA, bd("1500.00"), bd("10"), bd("150")),
            Entry("2", "p", d("2026-12-01"), EntryType.COMPRA, bd("3900.00"), bd("100"), bd("39")),
            Entry("3", "k", d("2026-12-12"), EntryType.PROVENTO, bd("11.00")),
            Entry("4", "c", d("2026-12-01"), EntryType.APLICACAO, bd("1000.00")),
        ),
        MarketData(closes = mapOf(
            "KNRI11" to DatedSeries(mapOf(d("2026-11-30") to bd("154.00"), d("2026-12-16") to bd("147.39"))),
            "PETR4" to DatedSeries(mapOf(d("2026-12-16") to bd("38.91"))),
        )),
        d("2026-12-16"),
        BusinessCalendar(),
    )

    @Test fun `INV-T-48-01 monthly report text has the headline, every asset's yield and the notice`() {
        val doc = Reports(ctx, input).month(YearMonth.of(2026, 12), "Fulano")
        val text = doc.text()
        // Dec: KNRI11 1540 -> 1473.90 + 11.00 = -55.10; PETR4 3900 -> 3891 = -9.00 (signed amounts use U+2212)
        assertContains(text, "Em dezembro sua carteira rendeu")
        listOf("KNRI11", "PETR4", "CDB Exemplo").forEach { assertContains(text, it) }
        assertFalse("CDBEXEMPLO" in text, "fixed income shows the name the user typed, not the internal code")
        assertContains(text, "\u2212 R$ 55,10")
        assertContains(text, "\u2212 R$ 9,00")
        assertContains(text, "Fulano")
        // the notice is in the footer of every page, drawn from this string
        assertEquals("Valores de renda fixa são estimativas brutas.", ctx.getString(R.string.pdf_aviso_rf))
    }

    @Test fun `year report and statement cover the period`() {
        val r = Reports(ctx, input)
        val year = r.year(2026, null).text()
        assertContains(year, "Novembro de 2026")
        assertFalse("Outubro de 2026" in year)
        assertContains(year, "R$ 11,00")
        val st = r.statement(d("2026-12-01"), d("2026-12-31"), null).text()
        assertContains(st, "01/12/2026")
        assertFalse("03/11/2026" in st)
    }

    @Test fun `INV-T-49-01 CSV is UTF-8 with BOM, semicolons and decimal comma`() {
        assertEquals("1234,56", Csv.money(bd("1234.56")))
        val bytes = Reports(ctx, input).entriesCsv()
        assertTrue(bytes.take(3) == listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val lines = text.trimEnd().split("\r\n")
        assertEquals(5, lines.size)
        assertTrue(lines.all { it.count { c -> c == ';' } == 9 })
        assertContains(text, "03/11/2026;KNRI11;Kinea Renda;FII;")
        assertContains(text, ";1500,00;")
        // a cell with ; is quoted
        assertEquals("\uFEFF\"a;b\";c\r\n", Csv.write(listOf(listOf("a;b", "c"))).toString(Charsets.UTF_8))
        assertContains(Reports(ctx, input).positionsCsv().toString(Charsets.UTF_8), "KNRI11;Kinea Renda;FII;10;150,00;1500,00;1473,90;")
        assertContains(Reports(ctx, input).yieldsCsv().toString(Charsets.UTF_8), "2026-11;KNRI11;0,00;1500,00;0,00;0,00;1540,00;40,00;2,67;")
    }

    @Test fun `INV-T-50-01 a shared file is gone once the clock passes 1 hour`() {
        val dir = Files.createTempDirectory("exp").toFile()
        var now = Instant.parse("2026-12-16T12:00:00Z")
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneId.of("UTC")
            override fun withZone(zone: ZoneId?) = this
            override fun instant() = now
        }
        val files = ExportFiles(dir, clock)
        val f: File = files.write("relatorio.pdf", byteArrayOf(1, 2, 3))
        now = now.plus(Duration.ofMinutes(59))
        files.cleanup()
        assertTrue(f.exists())
        now = now.plus(Duration.ofMinutes(2))
        files.cleanup()
        assertFalse(f.exists())
        // next start removes everything
        val g = files.write("b.csv", byteArrayOf(1))
        files.cleanup(all = true)
        assertFalse(g.exists())
    }
}
