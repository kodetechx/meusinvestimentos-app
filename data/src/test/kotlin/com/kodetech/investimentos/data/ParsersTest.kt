package com.kodetech.investimentos.data

import com.kodetech.investimentos.data.market.InvalidSourceData
import com.kodetech.investimentos.data.market.parseCotahist
import com.kodetech.investimentos.data.market.parseCvmInformeDiario
import com.kodetech.investimentos.data.market.parseMercadoBitcoin
import com.kodetech.investimentos.data.market.parseSgs
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

fun fixture(name: String) = ParsersTest::class.java.getResourceAsStream("/fixtures/$name")!!

/** Rewrites the first ZIP entry's text with [edit] and re-zips it (Latin-1). */
fun rezip(name: String, edit: (String) -> String): ByteArray {
    val z = ZipInputStream(fixture(name))
    val entry = z.nextEntry!!
    val text = edit(z.readBytes().toString(Charsets.ISO_8859_1))
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { it.putNextEntry(ZipEntry(entry.name)); it.write(text.toByteArray(Charsets.ISO_8859_1)) }
    return out.toByteArray()
}

class ParsersTest {
    @Test fun `COTAHIST fixture - closes of held tickers only, FATCOT applied`() {
        val s = parseCotahist(fixture("COTAHIST_D16122026.ZIP"), setOf("KNRI11", "PETR4", "NOPE3"))
        assertEquals(LocalDate.of(2026, 12, 16), s.date)
        assertEquals(mapOf("KNRI11" to BigDecimal("147.39"), "PETR4" to BigDecimal("38.91")), s.closes)
    }

    @Test fun `COTAHIST - FATCOT 100 divides the price`() {
        // pick any regular-lot ticker quoted per 100 units in the real fixture
        val line = ZipInputStream(fixture("COTAHIST_D16122026.ZIP")).also { it.nextEntry }
            .bufferedReader(Charsets.ISO_8859_1).lineSequence()
            .first { it.startsWith("01") && it.substring(24, 27) == "010" && it.substring(210, 217) == "0000100" }
        val t = line.substring(12, 24).trim()
        val raw = BigDecimal(line.substring(108, 121)).movePointLeft(2)
        val s = parseCotahist(fixture("COTAHIST_D16122026.ZIP"), setOf(t))
        assertEquals(0, raw.divide(BigDecimal(100)).compareTo(s.closes.getValue(t)))
    }

    @Test fun `INV-T-42-01 wrong trailer count is rejected and a zero price is dropped`() {
        val bad = rezip("COTAHIST_D16122026.ZIP") { it.replace("99COTAHIST.2026BOVESPA 2026121600000015343", "99COTAHIST.2026BOVESPA 2026121600000015000") }
        assertFailsWith<InvalidSourceData> { parseCotahist(bad.inputStream(), setOf("KNRI11")) }
        val zero = rezip("COTAHIST_D16122026.ZIP") { txt ->
            txt.lines().joinToString("\r\n") { l ->
                if (l.startsWith("01") && l.substring(12, 24).trim() == "KNRI11") l.substring(0, 108) + "0".repeat(13) + l.substring(121) else l
            }
        }
        assertTrue("KNRI11" !in parseCotahist(zero.inputStream(), setOf("KNRI11")).closes)
    }

    @Test fun `SGS fixtures`() {
        val cdi = parseSgs(fixture("sgs12.json").reader().readText())
        assertEquals(LocalDate.of(2026, 12, 1) to BigDecimal("0.050788"), cdi.first())
        val poup = parseSgs(fixture("sgs195.json").reader().readText(), keyByDataFim = true)
        assertEquals(LocalDate.of(2027, 1, 1) to BigDecimal("0.6714"), poup.first())
        assertEquals(11, parseSgs(fixture("sgs433.json").reader().readText()).size)
    }

    @Test fun `CVM fixture - only wanted CNPJ, class row preferred, subclass-only marked estimado`() {
        val rows = parseCvmInformeDiario(fixture("inf_diario_fi_202612_trimmed.zip"), setOf("00017024000153", "00832435000100"))
        assertTrue(rows.all { it.cnpj in setOf("00017024000153", "00832435000100") })
        val a = rows.first { it.cnpj == "00017024000153" && it.date == LocalDate.of(2026, 12, 1) }
        assertEquals(BigDecimal("45.685915400000"), a.quota)
        assertTrue(!a.estimado)
        val sub = rows.filter { it.cnpj == "00832435000100" && it.date == LocalDate.of(2026, 12, 1) }
        assertEquals(1, sub.size)
        assertTrue(sub.single().estimado)
    }

    @Test fun `Mercado Bitcoin fixture`() {
        val m = parseMercadoBitcoin(fixture("mb_tickers.json").reader().readText())
        assertEquals(BigDecimal("259551.00000000"), m.getValue("BTC-BRL").first)
        assertEquals(setOf("BTC-BRL", "ETH-BRL"), m.keys)
    }
}
