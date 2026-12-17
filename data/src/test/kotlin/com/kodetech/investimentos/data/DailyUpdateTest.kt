package com.kodetech.investimentos.data

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.market.AllowListInterceptor
import com.kodetech.investimentos.data.market.DailyUpdate
import com.kodetech.investimentos.data.market.FetchStatus
import com.kodetech.investimentos.data.market.Source
import com.kodetech.investimentos.data.market.SourceUrls
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.BRASILIA
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A clock the test moves (Brasília wall time). */
class TestClock(var now: ZonedDateTime) : Clock() {
    override fun getZone(): ZoneId = BRASILIA
    override fun withZone(zone: ZoneId?) = this
    override fun instant(): Instant = now.toInstant()
}

private val BR = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DailyUpdateTest {
    private val db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val paths = mutableListOf<String>()
    /** Replaces the Mercado Bitcoin answer (a 200 with an unexpected body). */
    @Volatile private var mbBody: String? = null
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.requestUrl!!.encodedPath
                synchronized(paths) { paths += p }
                fun file(name: String) = MockResponse().setBody(Buffer().readFrom(fixture(name)))
                return when {
                    p == "/b3/COTAHIST_D16122026.ZIP" -> file("COTAHIST_D16122026.ZIP")
                    p == "/b3/COTAHIST_D15122026.ZIP" -> file("COTAHIST_D15122026.ZIP")
                    p == "/b3/COTAHIST_M112026.ZIP" -> file("COTAHIST_M112026_trimmed.ZIP")
                    // real SGS answer for a window after the fixture's last value (recorded 16/12/2026)
                    p.startsWith("/bcb/") && LocalDate.parse(request.requestUrl!!.queryParameter("dataInicial"), BR) > LocalDate.of(2026, 12, 15) ->
                        MockResponse().setResponseCode(404).setBody("""{"erro":{"statusCode":404,"detail":"br.gov.bcb.pec.sgs.comum.excecoes.SGSNegocioException: Value(s) not found"}}""")
                    p.startsWith("/bcb/bcdata.sgs.") -> file("sgs" + p.removePrefix("/bcb/bcdata.sgs.").substringBefore('/') + ".json")
                    p == "/cvm/inf_diario_fi_202612.zip" -> file("inf_diario_fi_202612_trimmed.zip")
                    p == "/mb/tickers" && mbBody != null -> MockResponse().setBody(mbBody!!)
                    p == "/mb/tickers" -> file("mb_tickers.json")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
    }
    private val http = OkHttpClient.Builder().addInterceptor(AllowListInterceptor(setOf(server.hostName), requireHttps = false)).build()
    private val urls = SourceUrls(server.url("/b3/"), server.url("/bcb/"), server.url("/cvm/"), server.url("/mb/"))
    private val clock = TestClock(at(16, 12, 21, 30))
    private var unmetered = true
    private val update = DailyUpdate(db, http, BusinessCalendar(), clock, { unmetered }, urls)
    private val repo = PortfolioRepository(db, clock)

    @After fun tearDown() { server.shutdown(); db.close() }

    private fun at(day: Int, month: Int, h: Int, m: Int) = ZonedDateTime.of(2026, month, day, h, m, 0, 0, BRASILIA)

    private var n = 0
    private suspend fun hold(a: Asset, vararg es: Entry) = es.forEach { e ->
        clock.now = clock.now.plusSeconds(1)
        assertEquals(null, repo.save(a, e.copy(id = "e${++n}", assetId = a.id)).error)
    }
    private fun buy(day: String, q: String = "10") = Entry("", "", LocalDate.parse(day), EntryType.COMPRA, BigDecimal("100"), BigDecimal(q), BigDecimal("10"))
    private fun sell(day: String, q: String = "10") = buy(day, q).copy(tipo = EntryType.VENDA)
    private fun apply(day: String) = Entry("", "", LocalDate.parse(day), EntryType.APLICACAO, BigDecimal("1000"))

    @Test fun `INV-T-39-01 a CDB-only portfolio calls only BCB series 12`() = runBlocking {
        hold(Asset("cdb", AssetClass.CDB_LC, "CDB X", "CDBX", Indexador.CDI, BigDecimal("110"), LocalDate.of(2028, 1, 3)), apply("2026-12-01"))
        val r = update.run()
        assertEquals(setOf(Source.BCB), r.sources.keys)
        assertTrue(paths.isNotEmpty() && paths.all { it == "/bcb/bcdata.sgs.12/dados" }, "$paths")
        assertTrue(db.market().lastIndicatorDate("CDI_D") != null)
    }

    @Test fun `INV-T-39-02 only the held tickers are stored`() = runBlocking {
        hold(Asset("k", AssetClass.FII, "KNRI11", "KNRI11"), buy("2026-12-01"))
        hold(Asset("p", AssetClass.ACOES, "PETR4", "PETR4"), buy("2026-12-01"))
        hold(Asset("v", AssetClass.ACOES, "VALE3", "VALE3"), buy("2026-12-01"), sell("2026-12-02"))
        val r = update.run()
        assertEquals(FetchStatus.OK, r.sources.getValue(Source.B3).status)
        val prices = db.market().observePrices().first()
        assertEquals(setOf("KNRI11", "PETR4"), prices.map { it.symbol }.toSet())
        // first update also brings the previous session (INV-BR-22)
        assertEquals(setOf(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16)), prices.map { it.date }.toSet())
        assertEquals(0, BigDecimal("147.39").compareTo(prices.first { it.symbol == "KNRI11" && it.date.dayOfMonth == 16 }.close))
    }

    @Test fun `INV-T-40-01 a pull to refresh after success makes no B3 request`() = runBlocking {
        hold(Asset("k", AssetClass.FII, "KNRI11", "KNRI11"), buy("2026-12-01"))
        update.run()
        paths.clear()
        clock.now = at(16, 12, 22, 0)
        val r = update.run()
        assertTrue(paths.isEmpty(), "$paths")
        assertTrue(r.allDone)
        assertEquals(LocalDate.of(2026, 12, 16), r.refDate)
    }

    @Test fun `INV-T-40-02 three 404s mark the day NOT_PUBLISHED and stop`() = runBlocking {
        clock.now = at(17, 12, 21, 30) // Thursday: no fixture → 404
        hold(Asset("k", AssetClass.FII, "KNRI11", "KNRI11"), buy("2026-12-01"))
        assertEquals(1, update.run().sources.getValue(Source.B3).attempts)
        clock.now = at(17, 12, 23, 30)
        assertEquals(2, update.run().sources.getValue(Source.B3).attempts)
        clock.now = at(18, 12, 7, 0)
        val third = update.run().sources.getValue(Source.B3)
        assertEquals(FetchStatus.NOT_PUBLISHED, third.status)
        assertEquals(3, third.attempts)
        paths.clear()
        clock.now = at(18, 12, 8, 0)
        assertTrue(update.run().allDone)
        assertTrue(paths.none { it.startsWith("/b3/") }, "$paths")
    }

    @Test fun `INV-T-40-03 Saturday is NO_SESSION without any request`() = runBlocking {
        hold(Asset("k", AssetClass.FII, "KNRI11", "KNRI11"), buy("2026-12-01"))
        update.run() // Wednesday: KNRI11 already has its close
        paths.clear()
        clock.now = at(19, 12, 21, 30)
        val r = update.run()
        assertEquals(FetchStatus.NO_SESSION, r.sources.getValue(Source.B3).status)
        assertEquals(0, r.requestsMade)
    }

    @Test fun `INV-T-44-01 fund file only on unmetered network, once, held CNPJ only`() = runBlocking {
        hold(Asset("f", AssetClass.FUNDO, "Fundo A", "00017024000153"), apply("2026-12-01"))
        unmetered = false
        val r1 = update.run()
        assertTrue(r1.sources.getValue(Source.CVM).waitingWifi)
        assertTrue(paths.isEmpty())
        unmetered = true
        update.run()
        update.run()
        assertEquals(1, paths.count { it.startsWith("/cvm/") })
        val quotas = db.market().observeQuotas().first()
        assertTrue(quotas.isNotEmpty() && quotas.all { it.cnpj == "00017024000153" })
    }

    @Test fun `an asset added after the day's fetch gets its close on the next refresh`() = runBlocking {
        hold(Asset("k", AssetClass.FII, "KNRI11", "KNRI11"), buy("2026-12-01"))
        update.run()
        clock.now = at(16, 12, 22, 0)
        hold(Asset("p", AssetClass.ACOES, "PETR4", "PETR4"), buy("2026-12-16"))
        paths.clear()
        update.run()
        val petr = db.market().prices("PETR4")
        assertEquals(listOf(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16)), petr.map { it.date })
        // and once it has data the day is done again
        paths.clear()
        assertTrue(update.run().allDone)
        assertTrue(paths.isEmpty(), "$paths")
    }

    @Test fun `SGS 404 for a window without values is not a failure`() = runBlocking {
        // an indexed asset bought today: the first query starts 13 months back, so it still has data
        hold(Asset("cdb", AssetClass.CDB_LC, "CDB X", "CDBX", Indexador.CDI, BigDecimal("110"), LocalDate.of(2028, 1, 3)), apply("2026-12-16"))
        assertEquals(FetchStatus.OK, update.run().sources.getValue(Source.BCB).status)
        // next day the only new day (17/12) is not published yet → SGS 404 → still OK, nothing stored
        clock.now = at(17, 12, 21, 30)
        val before = db.market().lastIndicatorDate("CDI_D")
        assertEquals(FetchStatus.OK, update.run().sources.getValue(Source.BCB).status)
        assertEquals(before, db.market().lastIndicatorDate("CDI_D"))
    }

    @Test fun `INV-BR-34 Completar historico downloads only missing complete months, only on unmetered network`() = runBlocking {
        hold(Asset("p", AssetClass.ACOES, "PETR4", "PETR4"), buy("2026-11-03"))
        assertEquals(DailyUpdate.Completion.NeedsUnmetered, update.completeHistory(unmetered = false))
        assertTrue(paths.isEmpty())
        val r = update.completeHistory(unmetered = true)
        // October (month before the first entry) is asked and missing in the mock; November comes from the monthly file
        assertEquals(listOf("/b3/COTAHIST_M102026.ZIP", "/b3/COTAHIST_M112026.ZIP"), paths)
        assertEquals(DailyUpdate.Completion.Done(listOf(java.time.YearMonth.of(2026, 11))), r)
        val nov = db.market().prices("PETR4")
        assertEquals(19, nov.size)
        assertEquals(LocalDate.of(2026, 11, 30), nov.last().date)
        assertEquals(0, BigDecimal("41.83").compareTo(nov.last().close)) // PETR4 close on 30/11/2026 in the real file
        paths.clear()
        update.completeHistory(unmetered = true)
        assertEquals(listOf("/b3/COTAHIST_M102026.ZIP"), paths) // November is not downloaded again
    }

    @Test fun `INV-BR-34 an entry older than the stored indicator history fills the gap the same day`() = runBlocking {
        hold(Asset("c1", AssetClass.CDB_LC, "CDB 1", "CDB1", Indexador.CDI, BigDecimal("100"), LocalDate.of(2028, 1, 3)), apply("2026-12-16"))
        update.run()
        paths.clear()
        clock.now = at(16, 12, 22, 0)
        hold(Asset("c2", AssetClass.CDB_LC, "CDB 2", "CDB2", Indexador.CDI, BigDecimal("100"), LocalDate.of(2028, 1, 3)), apply("2025-01-02"))
        update.run()
        val q = server.requestCount
        assertTrue(paths.any { it == "/bcb/bcdata.sgs.12/dados" }, "$paths ($q)")
    }

    @Test fun `INV-BR-44a nothing held means no update at all`() = runBlocking {
        val r = update.run()
        assertTrue(r.sources.isEmpty())
        assertEquals(0, r.requestsMade)
    }

    @Test fun `crypto pairs go to Mercado Bitcoin in one request`() = runBlocking {
        hold(Asset("b", AssetClass.CRIPTO, "BTC", "BTC"), buy("2026-12-01", "0.01"))
        update.run()
        assertEquals(listOf("/mb/tickers"), paths)
        assertEquals("BTC-BRL", server.takeRequest().requestUrl!!.queryParameter("symbols"))
    }

    @Test fun `an unexpected answer counts as a failed attempt instead of ending the update`() = runBlocking {
        hold(Asset("b", AssetClass.CRIPTO, "BTC", "BTC"), buy("2026-12-01", "0.01"))
        mbBody = """{"message":"temporarily unavailable"}"""
        val r = update.run()
        assertEquals(FetchStatus.ERROR, r.sources.getValue(Source.MB).status)
        assertEquals(1, r.sources.getValue(Source.MB).attempts)
    }
}
