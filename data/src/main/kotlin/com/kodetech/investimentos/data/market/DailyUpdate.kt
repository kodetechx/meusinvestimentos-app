package com.kodetech.investimentos.data.market

import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.db.DailyFetchLogEntity
import com.kodetech.investimentos.data.db.FundQuotaEntity
import com.kodetech.investimentos.data.db.IndicatorHistoryEntity
import com.kodetech.investimentos.data.db.PriceHistoryEntity
import com.kodetech.investimentos.data.toDomain
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.calendar.BRASILIA
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.domain.portfolio.MarketSchedule
import com.kodetech.investimentos.domain.portfolio.isOpen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class Source { B3, BCB, CVM, MB }

enum class FetchStatus { OK, NO_SESSION, NOT_PUBLISHED, ERROR }

/** Base URLs of the four sources (MockWebServer in tests). */
data class SourceUrls(
    val b3: HttpUrl = "https://bvmf.bmfbovespa.com.br/InstDados/SerHist/".toHttpUrl(),
    val bcb: HttpUrl = "https://api.bcb.gov.br/dados/serie/".toHttpUrl(),
    val cvm: HttpUrl = "https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/".toHttpUrl(),
    val mb: HttpUrl = "https://api.mercadobitcoin.net/api/v4/".toHttpUrl(),
)

/** Indicator codes of §8 and the SGS series behind each. */
enum class Indicator(val code: String, val sgs: Int, val keyByDataFim: Boolean = false) {
    CDI_D("CDI_D", 12), SELIC_D("SELIC_D", 11), IPCA_M("IPCA_M", 433), POUP_195("POUP_195", 195, keyByDataFim = true),
}

/** One source's state for the reference date. [pending]: failed or waiting, will be tried again. */
data class SourceState(val status: FetchStatus?, val attempts: Int, val waitingWifi: Boolean = false) {
    val done get() = status == FetchStatus.OK || status == FetchStatus.NO_SESSION || attempts >= MarketSchedule.MAX_ATTEMPTS
    val pending get() = !done
}

data class UpdateReport(val refDate: LocalDate, val sources: Map<Source, SourceState>, val requestsMade: Int) {
    /** "Já atualizado": every source the portfolio needs is done for [refDate]. */
    val allDone get() = sources.values.all { it.done }
}

private val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMM")

/**
 * INV-BR-39/40/44/44a: one update a day after the close, only for what the user holds, at most one successful
 * fetch per source per reference date, at most [MarketSchedule.MAX_ATTEMPTS] attempts. Validated data only
 * (INV-BR-42). Requests carry only file names, series codes, dates and crypto pairs (INV-BR-06).
 */
class DailyUpdate(
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val cal: BusinessCalendar,
    private val clock: Clock,
    /** INV-BR-44: true when the network is unmetered or the user allowed fund files over mobile data. */
    private val fundDownloadAllowed: suspend () -> Boolean,
    private val urls: SourceUrls = SourceUrls(),
) {
    private val dao = db.market()
    private var requests = 0

    suspend fun run(): UpdateReport = withContext(Dispatchers.IO) {
        requests = 0
        val now = ZonedDateTime.now(clock).withZoneSameInstant(BRASILIA)
        val ref = MarketSchedule.referenceDate(now)
        val entries = db.entries().all().map { it.toDomain() }.groupBy { it.assetId }
        val held = db.assets().all().map { it.toDomain() }.filter { isOpen(it, entries[it.id].orEmpty()) }

        val tickers = held.filter { it.classe.isB3Listed }.mapNotNull { it.quoteSymbol }.toSet()
        val pairs = held.filter { it.classe == AssetClass.CRIPTO }.mapNotNull { it.quoteSymbol }.toSet()
        val cnpjs = held.filter { it.classe == AssetClass.FUNDO }.map { it.codigo }.toSet()
        // oldest entry date per indicator the held assets need (INV-BR-34)
        val series = HashMap<Indicator, LocalDate>()
        for (a in held) {
            val ind = when {
                a.classe == AssetClass.POUPANCA -> Indicator.POUP_195
                a.indexador == Indexador.CDI -> Indicator.CDI_D
                a.indexador == Indexador.SELIC -> Indicator.SELIC_D
                a.indexador == Indexador.IPCA -> Indicator.IPCA_M
                else -> null
            } ?: continue
            val first = entries[a.id].orEmpty().minOf { it.data }
            series[ind] = minOf(series[ind] ?: first, first)
        }

        val out = LinkedHashMap<Source, SourceState>()
        // an asset added after today's fetch still has no data at all: its source is tried again (within the attempt limit)
        val priced = dao.pricedSymbols().toSet()
        val newTickers = tickers - priced
        if (tickers.isNotEmpty()) out[Source.B3] = attempt(Source.B3, ref, newTickers.isNotEmpty()) { fetchB3(ref, tickers, newTickers) }
        // a series never fetched, or an entry older than its stored start, makes BCB pending again
        val bcbMissing = series.any { (ind, oldest) -> dao.firstIndicatorDate(ind.code)?.let { oldest.isBefore(it) && oldest.isAfter(ref.minusYears(10)) } ?: true }
        if (series.isNotEmpty()) out[Source.BCB] = attempt(Source.BCB, ref, bcbMissing) { fetchBcb(ref, series) }
        if (cnpjs.isNotEmpty()) {
            val missing = (cnpjs - dao.quotaCnpjs().toSet()).isNotEmpty()
            out[Source.CVM] = if (fundDownloadAllowed()) attempt(Source.CVM, ref, missing) { fetchCvm(ref, cnpjs) }
            else state(Source.CVM, ref).let { if (it.done && !missing) it else it.copy(waitingWifi = true) }
        }
        if (pairs.isNotEmpty()) out[Source.MB] = attempt(Source.MB, ref, (pairs - priced).isNotEmpty()) { fetchMb(pairs) }
        UpdateReport(ref, out, requests)
    }

    private suspend fun state(src: Source, ref: LocalDate): SourceState =
        dao.log(src.name, ref)?.let { SourceState(FetchStatus.valueOf(it.status), it.attempts) } ?: SourceState(null, 0)

    private suspend fun attempt(src: Source, ref: LocalDate, missingData: Boolean, block: suspend () -> FetchStatus): SourceState {
        val before = state(src, ref)
        if (before.done && !(missingData && before.attempts < MarketSchedule.MAX_ATTEMPTS)) return before
        val requestsBefore = requests
        // INV-R6: errors are reduced to a status; nothing about the user's holdings is logged
        // any failure (network, unexpected answer, parser) counts as an attempt, so the limit still applies
        val status = try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchStatus.ERROR }
        // a day without session that needed no download costs no attempt
        val attempts = if (status == FetchStatus.NO_SESSION && requests == requestsBefore) before.attempts else before.attempts + 1
        dao.upsertLog(DailyFetchLogEntity(src.name, ref, status.name, attempts, clock.instant()))
        return SourceState(status, attempts)
    }

    private fun get(url: HttpUrl): Response {
        requests++
        return http.newCall(Request.Builder().url(url).build()).execute()
    }

    private suspend fun fetchB3(ref: LocalDate, tickers: Set<String>, newTickers: Set<String>): FetchStatus {
        if (!cal.isB3Session(ref)) {
            // a ticker added on a weekend or holiday gets the last session's close (and the one before it)
            if (newTickers.isNotEmpty()) {
                val last = cal.lastSessionOnOrBefore(ref)
                if (fetchB3Session(last, newTickers) == FetchStatus.OK) {
                    runCatching { fetchB3Session(cal.lastSessionOnOrBefore(last.minusDays(1)), newTickers) }
                }
            }
            return FetchStatus.NO_SESSION
        }
        val status = fetchB3Session(ref, tickers)
        // INV-BR-22: a ticker's first update also brings the previous session, so the session change exists from day one
        if (status == FetchStatus.OK && newTickers.isNotEmpty()) {
            runCatching { fetchB3Session(cal.lastSessionOnOrBefore(ref.minusDays(1)), newTickers) }
        }
        return status
    }

    private suspend fun fetchB3Session(day: LocalDate, tickers: Set<String>): FetchStatus {
        get(urls.b3.newBuilder().addPathSegment(day.cotahistName()).build()).use { r ->
            if (r.code == 404) return FetchStatus.NOT_PUBLISHED
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val s = parseCotahist(r.body!!.byteStream(), tickers)
            if (s.date != day) throw InvalidSourceData("arquivo de outra data")
            val now = clock.instant()
            dao.upsertPrices(s.closes.map { (t, c) -> PriceHistoryEntity(t, Source.B3.name, s.date, c, now) })
            return FetchStatus.OK
        }
    }

    private suspend fun fetchBcb(ref: LocalDate, series: Map<Indicator, LocalDate>): FetchStatus {
        for ((ind, oldest) in series) {
            val first = dao.firstIndicatorDate(ind.code)
            val last = dao.lastIndicatorDate(ind.code)
            // first fetch also covers what the Cotações tab shows (latest rate, IPCA 12 months)
            val windows = if (first == null || last == null) listOf(minOf(oldest, ref.minusMonths(13)) to ref)
            else buildList {
                // INV-BR-34: an entry older than the stored history (new asset, edited date) fills the gap before it
                if (oldest.isBefore(first)) add(oldest to first.minusDays(1))
                add(last.plusDays(1) to ref)
            }
            for ((start, end) in windows) fetchSgs(ind, start, end)
        }
        return FetchStatus.OK
    }

    private suspend fun fetchSgs(ind: Indicator, start: LocalDate, end: LocalDate) {
        var from = start
        if (ind == Indicator.POUP_195) from = from.minusMonths(1) // keyed by dataFim; query by period start
        if (ind == Indicator.IPCA_M) from = from.withDayOfMonth(1)
        from = maxOf(from, end.minusYears(10).plusDays(1)) // BCB: at most 10 years per query
        if (from.isAfter(end)) return
        val url = urls.bcb.newBuilder().addPathSegment("bcdata.sgs.${ind.sgs}").addPathSegment("dados")
            .addQueryParameter("formato", "json")
            .addQueryParameter("dataInicial", from.br())
            .addQueryParameter("dataFinal", end.br())
            .build()
        val rows = get(url).use { r ->
            // SGS answers 404 "Value(s) not found" for a window with no values yet (the CDI of day D comes out on D+1)
            if (r.code == 404) return
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body!!.string()
            if (!body.trimStart().startsWith("[")) throw InvalidSourceData("resposta inesperada")
            parseSgs(body, ind.keyByDataFim)
        }
        val now = clock.instant()
        dao.upsertIndicators(rows.map { (d, v) -> IndicatorHistoryEntity(ind.code, d, v, now) })
    }

    sealed interface Completion {
        data class Done(val months: List<java.time.YearMonth>) : Completion
        data object NeedsUnmetered : Completion
        data object Failed : Completion
    }

    /**
     * INV-BR-34 "Completar histórico": by the user's tap only, on an unmetered network, downloads the B3 monthly files
     * (last 12 complete months) for months where a held ticker has no close, and keeps only the user's tickers.
     */
    suspend fun completeHistory(unmetered: Boolean): Completion = withContext(Dispatchers.IO) {
        if (!unmetered) return@withContext Completion.NeedsUnmetered
        val today = ZonedDateTime.now(clock).withZoneSameInstant(BRASILIA).toLocalDate()
        val entries = db.entries().all().map { it.toDomain() }.groupBy { it.assetId }
        val held = db.assets().all().map { it.toDomain() }.filter { it.classe.isB3Listed && isOpen(it, entries[it.id].orEmpty()) }
        val tickers = held.mapNotNull { it.quoteSymbol }.toSet()
        if (tickers.isEmpty()) return@withContext Completion.Done(emptyList())
        val have = dao.b3Prices().groupBy { it.symbol }.mapValues { (_, l) -> l.map { java.time.YearMonth.from(it.date) }.toSet() }
        val current = java.time.YearMonth.from(today)
        val needed = sortedSetOf<java.time.YearMonth>()
        for (a in held) {
            val firstEntry = entries[a.id].orEmpty().minOf { it.data }
            // the month before the first entry gives V_ini of the first month
            var m = maxOf(java.time.YearMonth.from(firstEntry).minusMonths(1), current.minusMonths(12))
            while (m < current) {
                if (m !in have[a.quoteSymbol].orEmpty()) needed += m
                m = m.plusMonths(1)
            }
        }
        val done = mutableListOf<java.time.YearMonth>()
        try {
            for (m in needed) {
                get(urls.b3.newBuilder().addPathSegment(m.cotahistMonthName()).build()).use { r ->
                    if (r.code == 404) return@use
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    val (_, sessions) = parseCotahistSessions(r.body!!.byteStream(), tickers)
                    val now = clock.instant()
                    dao.upsertPrices(sessions.flatMap { s -> s.closes.map { (t, c) -> PriceHistoryEntity(t, Source.B3.name, s.date, c, now) } })
                    done += m
                }
            }
        } catch (_: IOException) { return@withContext Completion.Failed } catch (_: InvalidSourceData) { return@withContext Completion.Failed }
        Completion.Done(done)
    }

    private suspend fun fetchCvm(ref: LocalDate, cnpjs: Set<String>): FetchStatus {
        // the current month's file may not exist yet on its first days: fall back to the previous month
        for (month in listOf(ref, ref.minusMonths(1))) {
            get(urls.cvm.newBuilder().addPathSegment("inf_diario_fi_${month.format(MONTH)}.zip").build()).use { r ->
                if (r.code == 404) return@use
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val rows = parseCvmInformeDiario(r.body!!.byteStream(), cnpjs)
                dao.upsertQuotas(rows.map { FundQuotaEntity(it.cnpj, it.date, it.quota, it.estimado) })
                return FetchStatus.OK
            }
        }
        return FetchStatus.NOT_PUBLISHED
    }

    private suspend fun fetchMb(pairs: Set<String>): FetchStatus {
        val url = urls.mb.newBuilder().addPathSegment("tickers").addQueryParameter("symbols", pairs.sorted().joinToString(",")).build()
        val quotes = get(url).use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            parseMercadoBitcoin(r.body!!.string())
        }
        val now = clock.instant()
        dao.upsertPrices(quotes.map { (pair, q) ->
            PriceHistoryEntity(pair, Source.MB.name, q.second.atZone(BRASILIA).toLocalDate(), q.first, now)
        })
        return FetchStatus.OK
    }
}
