package com.kodetech.investimentos

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Cupom
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryError
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.ProventoKind
import com.kodetech.investimentos.domain.portfolio.MarketData
import com.kodetech.investimentos.domain.portfolio.Valuator
import com.kodetech.investimentos.domain.portfolio.isOpen
import com.kodetech.investimentos.importacao.B3Extract
import com.kodetech.investimentos.importacao.B3FormatException
import com.kodetech.investimentos.importacao.B3Importer
import com.kodetech.investimentos.importacao.B3Layout
import com.kodetech.investimentos.importacao.B3Negociacao
import com.kodetech.investimentos.importacao.B3RendaFixa
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** P11 (addendum v1.0.1): the B3 "Movimentação" extract (§27). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class P11B3MovimentacaoTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val nota = "Importado da B3"
    private val header = listOf("Entrada/Saída", "Data", "Movimentação", "Produto", "Instituição", "Quantidade", "Preço unitário", "Valor da Operação")
    private val knri = "KNRI11 - KINEA RENDA IMOBILIÁRIA FDO INV IMOB - FII"
    private val inst = "CORRETORA EXEMPLO S.A."

    private fun mov(vararg rows: List<Any?>) = B3Negociacao.read(xlsx(listOf(header) + rows).inputStream())
    private fun bd(s: String) = BigDecimal(s)
    private fun d(s: String) = LocalDate.parse(s)
    private fun assertBd(expected: String, actual: BigDecimal?) = assertEquals(0, bd(expected).compareTo(actual), "$expected ≠ $actual")

    // ---------- the owner's file (§21.3) ----------
    // Neither the extract nor what it must give is committed (personal data): both live in the git-ignored
    // app/src/test/resources/b3/. Without them these three tests are skipped. esperado.properties:
    //   linhas=40                         rows of the file, imported or ignored
    //   importados=25, ignorados=15
    //   classes=XPLG11:FII,BOVA11:ETF     answers for the tickers ending in 11
    //   cdb.vencimento=2030-01-02         every new CDB at 100 % do CDI until then
    //   entrada.<code>=<quantity>|<value> sum of buys and applications (quantity may be empty)
    //   saida.<code>=<quantity>|<value>   sum of sales and withdrawals
    //   proventos.<code>=2026-01-15:7.5,2026-02-13:8
    //   encerrado.<code>=<realized>       an asset fully sold
    //   cdb.quantos=2, cdb.valor=3000
    //   parte.desde=2026-01-02, parte.importados=10   INV-T-72-01: that part first, then the whole file

    private fun fixture(): Pair<B3Extract, java.util.Properties> {
        val s = javaClass.getResourceAsStream("/b3/movimentacao.xlsx")
        val p = javaClass.getResourceAsStream("/b3/esperado.properties")
        assumeTrue("owner's extract and expected values are kept out of git (§21.3)", s != null && p != null)
        return s!!.use(B3Negociacao::read) to java.util.Properties().apply { p!!.reader(Charsets.UTF_8).use(::load) }
    }

    private fun java.util.Properties.int(k: String) = getProperty(k).trim().toInt()

    private val cdi = { codigo: String, f: B3RendaFixa, vencimento: LocalDate ->
        Asset(codigo, f.classe, f.nome, codigo, Indexador.CDI, bd("100"), vencimento)
    }

    /** INV-T-70-01's answers: the 11 tickers as given, every CDB 100 % do CDI, Tesouro Selic at spread 0. */
    private suspend fun importOwner(x: B3Extract, e: java.util.Properties) = B3Importer(app.portfolio).let { imp ->
        val p = imp.preview(x)
        val classes = e.getProperty("classes").orEmpty().split(",").filter { it.isNotBlank() }
            .associate { it.substringBefore(":").trim() to AssetClass.valueOf(it.substringAfter(":").trim()) }
        val vencimento = d(e.getProperty("cdb.vencimento").trim())
        imp.import(x, p.known + classes, nota, p.novas.mapValues { (c, f) ->
            if (f.classe == AssetClass.TESOURO) Asset(c, f.classe, f.nome, c, f.indexador, BigDecimal.ZERO, d("${f.ano}-03-01"), cupom = f.cupom)
            else cdi(c, f, vencimento)
        })
    }

    @Test fun `INV-T-67-01 the owner's file is read as Movimentação and every row is accounted for`() {
        val (x, e) = fixture()
        assertEquals(B3Layout.MOVIMENTACAO, x.layout)
        assertEquals(e.int("linhas"), x.trades.size + x.ignored)
    }

    @Test fun `INV-T-70-01 and INV-T-77-01 the owner's file gives the broker's positions`() = runBlocking {
        val (x, e) = fixture()
        val r = importOwner(x, e)
        assertEquals(e.int("importados"), r.imported)
        assertEquals(emptyList(), r.refused)
        assertEquals(emptyList(), r.skipped)
        assertEquals(e.int("ignorados"), r.ignored)
        val assets = app.portfolio.assets.first()
        val entries = app.portfolio.entries.first()
        assertEquals(e.int("importados"), entries.size)
        fun of(codigo: String) = entries.filter { en -> en.assetId == assets.single { it.codigo == codigo }.id }
        fun sum(l: List<Entry>, f: (Entry) -> BigDecimal?) = l.fold(BigDecimal.ZERO) { a, en -> a + (f(en) ?: BigDecimal.ZERO) }
        fun check(prefix: String, tipos: Set<EntryType>) = e.stringPropertyNames().filter { it.startsWith(prefix) }.forEach { k ->
            val l = of(k.removePrefix(prefix)).filter { it.tipo in tipos }
            val (q, v) = e.getProperty(k).split("|").map(String::trim)
            if (q.isNotEmpty()) assertBd(q, sum(l) { it.quantidade })
            assertBd(v, sum(l) { it.valor })
        }
        check("entrada.", setOf(EntryType.COMPRA, EntryType.APLICACAO))
        check("saida.", setOf(EntryType.VENDA, EntryType.RESGATE))
        e.stringPropertyNames().filter { it.startsWith("proventos.") }.forEach { k ->
            val l = of(k.removePrefix("proventos.")).filter { it.tipo == EntryType.PROVENTO }.sortedBy { it.data }
            val want = e.getProperty(k).split(",").map { it.trim().split(":").let { (dt, v) -> d(dt) to bd(v) } }
            assertEquals(want.map { it.first }, l.map { it.data })
            want.zip(l).forEach { (w, en) -> assertBd(w.second.toPlainString(), en.valor) }
            assertTrue(l.all { it.subtipoProvento == ProventoKind.RENDIMENTO })
        }
        e.stringPropertyNames().filter { it.startsWith("encerrado.") }.forEach { k ->
            val a = assets.single { it.codigo == k.removePrefix("encerrado.") }
            val l = of(a.codigo)
            assertTrue(!isOpen(a, l))
            assertBd(e.getProperty(k).trim(), Valuator(BusinessCalendar(), MarketData()).value(a, l, l.maxOf { it.data }).realizado.setScale(2, java.math.RoundingMode.HALF_EVEN))
        }
        val cdbs = assets.filter { it.classe == AssetClass.CDB_LC }
        assertEquals(e.int("cdb.quantos"), cdbs.size)
        assertBd(e.getProperty("cdb.valor").trim(), sum(entries.filter { en -> cdbs.any { it.id == en.assetId } }) { it.valor })
    }

    @Test fun `INV-T-72-01 importing the owner file again adds nothing, a recent part first then the whole file`() = runBlocking {
        val (x, e) = fixture()
        val part = x.copy(trades = x.trades.filter { !it.data.isBefore(d(e.getProperty("parte.desde").trim())) })
        assertEquals(e.int("parte.importados"), importOwner(part, e).imported)
        assertEquals(e.int("importados") - e.int("parte.importados"), importOwner(x, e).imported)
        val again = importOwner(x, e)
        assertEquals(0, again.imported)
        assertEquals(e.int("importados"), again.existing)
    }

    // ---------- synthetic files ----------

    @Test fun `INV-T-67-03 a sheet with neither header is refused with the new text`() {
        assertFailsWith<B3FormatException> { B3Negociacao.read(xlsx(listOf(listOf("Data", "Produto", "Valor"), listOf("01/12/2026", "X", 1))).inputStream()) }
        assertEquals("Este arquivo não é um extrato de Movimentação ou de Negociação da B3 em Excel. Nada foi importado.", app.getString(R.string.b3_invalido))
    }

    @Test fun `INV-T-67-04 columns in another order with an extra column read the same`() {
        val row = listOf("Credito", "04/11/2026", "Transferência - Liquidação", knri, inst, 5, 150.10, 750.5)
        val order = listOf(7, 3, 0, 6, 2, 5, 1, 4)
        val other = B3Negociacao.read(xlsx(listOf(order.map(header::get) + "Extra", order.map(row::get) + "x")).inputStream())
        assertEquals(mov(row).trades, other.trades)
        assertEquals(1, other.trades.size)
    }

    @Test fun `INV-T-68-01 a dash is no value, and both spellings of Transferência are transfers`() {
        val x = mov(
            listOf("Credito", "04/11/2026", "Transferência - Liquidação", knri, inst, 5, "-", "-"),
            listOf("Credito", "05/11/2026", "Transferência", knri, inst, 5, "-", "-"),
            listOf("Debito", "05/11/2026", "Transferencia", "Tesouro Selic 2031", inst, 0.1, "-", "-"),
        )
        assertEquals(emptyList(), x.trades)
        assertEquals(1, x.semValor)
        assertEquals(2, x.transferencias)
    }

    @Test fun `INV-T-69-01 product names become assets`() {
        assertEquals("KNRI11" to null, B3Negociacao.product(knri))
        assertEquals("PETR4" to null, B3Negociacao.product("PETR4F - PETROBRAS PN"))
        assertEquals("TESOUROSELIC2031" to B3RendaFixa(AssetClass.TESOURO, "Tesouro Selic 2031", Indexador.SELIC, 2031), B3Negociacao.product("Tesouro Selic 2031"))
        assertEquals(
            B3RendaFixa(AssetClass.TESOURO, "Tesouro IPCA+ com Juros Semestrais 2035", Indexador.IPCA, 2035, Cupom.SEMIANNUAL),
            B3Negociacao.product("Tesouro IPCA+ com Juros Semestrais 2035")?.second,
        )
        assertEquals("CDB1234WXYZ" to B3RendaFixa(AssetClass.CDB_LC, "CDB1234WXYZ"), B3Negociacao.product("CDB - CDB1234WXYZ"))
        assertEquals(null, B3Negociacao.product("ALGO DESCONHECIDO"))
    }

    @Test fun `INV-T-70-02 and INV-T-73-01 a Debito settlement is a sale, accepted on the day of the buy`() = runBlocking {
        val x = mov(
            listOf("Debito", "04/11/2026", "Transferência - Liquidação", knri, inst, 2, 151, 302),
            listOf("Credito", "04/11/2026", "Transferência - Liquidação", knri, inst, 5, 150.10, 750.5),
        )
        val r = B3Importer(app.portfolio).import(x, mapOf("KNRI11" to AssetClass.FII), nota)
        assertEquals(2, r.imported)
        assertEquals(emptyList(), r.refused)
        val sale = app.portfolio.entries.first().single { it.tipo == EntryType.VENDA }
        assertBd("2", sale.quantidade)
    }

    @Test fun `INV-T-70-03 an unmapped movement is named, never guessed`() {
        val x = mov(listOf("Credito", "04/11/2026", "Desdobro", "PETR4 - PETROBRAS PN", inst, 100, "-", "-"))
        assertEquals(emptyList(), x.trades)
        assertEquals(mapOf("Desdobro" to 1), x.outros)
    }

    @Test fun `INV-T-71-01 a Movimentação file with trades shows the settlement notice`() = runBlocking {
        val p = B3Importer(app.portfolio).preview(mov(listOf("Credito", "04/11/2026", "Transferência - Liquidação", knri, inst, 5, 150.10, 750.5)))
        assertTrue(p.liquidacao)
    }

    @Test fun `INV-T-72-02 a Negociação trade is the same as its settlement two business days later`() = runBlocking {
        val neg = B3Negociacao.read(xlsx(listOf(
            listOf("Data do Negócio", "Tipo de Movimentação", "Mercado", "Código de Negociação", "Quantidade", "Preço"),
            listOf("30/10/2026", "Compra", "Mercado à Vista", "KNRI11", 5, 150.10),
        )).inputStream())
        val imp = B3Importer(app.portfolio)
        assertEquals(1, imp.import(neg, mapOf("KNRI11" to AssetClass.FII), nota).imported)
        // 02/11/2026 is a holiday: 30/10 → 04/11 is 2 business days
        val r = imp.import(mov(listOf("Credito", "04/11/2026", "Transferência - Liquidação", knri, inst, 5, 150.10, 750.5)), mapOf("KNRI11" to AssetClass.FII), nota)
        assertEquals(0 to 1, r.imported to r.existing)
    }

    @Test fun `INV-T-72-03 a hand-typed income is not added again`() = runBlocking {
        val k = Asset("k", AssetClass.FII, "KNRI11", "KNRI11")
        app.portfolio.save(k, Entry("c", "k", d("2026-11-04"), EntryType.COMPRA, bd("750.50"), bd("5"), bd("150.10")))
        app.portfolio.save(k, Entry("p", "k", d("2026-12-14"), EntryType.PROVENTO, bd("9.00"), subtipoProvento = ProventoKind.RENDIMENTO))
        val r = B3Importer(app.portfolio).import(mov(listOf("Credito", "14/12/2026", "Rendimento", knri, inst, 14, 0.64286, 9)), mapOf("KNRI11" to AssetClass.FII), nota)
        assertEquals(0 to 1, r.imported to r.existing)
    }

    @Test fun `INV-T-72-04 a hand-converted Negociação file with settlement dates is not duplicated`() = runBlocking {
        val neg = B3Negociacao.read(xlsx(listOf(
            listOf("Data do Negócio", "Tipo de Movimentação", "Código de Negociação", "Quantidade", "Preço"),
            listOf("04/11/2026", "Compra", "KNRI11", 5, 150.10),
        )).inputStream())
        val imp = B3Importer(app.portfolio)
        imp.import(neg, mapOf("KNRI11" to AssetClass.FII), nota)
        val r = imp.import(mov(listOf("Credito", "04/11/2026", "Transferência - Liquidação", knri, inst, 5, 150.10, 750.5)), mapOf("KNRI11" to AssetClass.FII), nota)
        assertEquals(0 to 1, r.imported to r.existing)
    }

    @Test fun `INV-T-75-01 a skipped product is not imported and is reported`() = runBlocking {
        val x = mov(
            listOf("Credito", "17/06/2026", "APLICAÇÃO", "CDB - CDB1234WXYZ", inst, 100000, 0.01, 1000),
            listOf("Credito", "18/06/2026", "APLICAÇÃO", "CDB - CDB0000ABCD", inst, 160000, 0.01, 1600),
        )
        val imp = B3Importer(app.portfolio)
        val p = imp.preview(x)
        assertEquals(setOf("CDB1234WXYZ", "CDB0000ABCD"), p.novas.keys)
        val r = imp.import(x, emptyMap(), nota, mapOf("CDB1234WXYZ" to null, "CDB0000ABCD" to cdi("CDB0000ABCD", p.novas.getValue("CDB0000ABCD"), d("2028-06-17"))))
        assertEquals(1, r.imported)
        assertEquals(listOf("CDB1234WXYZ"), r.skipped)
        assertEquals(listOf("CDB0000ABCD"), app.portfolio.assets.first().map { it.codigo })
    }

    @Test fun `INV-T-75-02 a product already in the app is not asked`() = runBlocking {
        val cdb = Asset("c", AssetClass.CDB_LC, "CDB1234WXYZ", "CDB1234WXYZ", Indexador.CDI, bd("110"), d("2028-06-17"))
        app.portfolio.save(cdb, Entry("a", "c", d("2026-01-05"), EntryType.APLICACAO, bd("500")))
        val x = mov(listOf("Credito", "17/06/2026", "APLICAÇÃO", "CDB - CDB1234WXYZ", inst, 100000, 0.01, 1000))
        val imp = B3Importer(app.portfolio)
        assertEquals(emptyMap(), imp.preview(x).novas)
        assertEquals(1, imp.import(x, emptyMap(), nota).imported)
        assertBd("110", app.portfolio.assets.first().single().taxa)
    }

    @Test fun `INV-T-78-02 a Tesouro sale is checked in titles, not against the curve value`() = runBlocking {
        val t = Asset("t", AssetClass.TESOURO, "Tesouro Selic 2029", "TESOUROSELIC2029", Indexador.SELIC, BigDecimal.ZERO, d("2029-03-01"))
        app.portfolio.save(t, Entry("a", "t", d("2026-01-05"), EntryType.APLICACAO, bd("1000"), bd("0.1"), bd("10000")))
        // above the R$ 1.000,00 the curve shows without market data: the market price differs, the sale is accepted
        assertEquals(null, app.portfolio.save(t, Entry("r1", "t", d("2026-06-01"), EntryType.RESGATE, bd("1100"), bd("0.05"), bd("22000"))).error)
        val e = app.portfolio.save(t, Entry("r2", "t", d("2026-07-01"), EntryType.RESGATE, bd("700"), bd("0.06"), bd("11666"))).error
        assertTrue(e is EntryError.Oversold)
        assertBd("0.05", e.available)
    }
}
