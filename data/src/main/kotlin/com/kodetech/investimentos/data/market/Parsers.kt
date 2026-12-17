package com.kodetech.investimentos.data.market

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

/** A source answered with data that fails validation (INV-BR-42): discarded, previous values kept. */
class InvalidSourceData(message: String) : Exception(message)

private val BR_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val B3_DATE: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
private val HUNDRED = BigDecimal(100)

/** Opens the first entry of a ZIP stream. */
private fun firstEntry(zip: InputStream): ZipInputStream =
    ZipInputStream(zip).also { it.nextEntry ?: throw InvalidSourceData("ZIP vazio") }

/** Closing prices of one COTAHIST session for the wanted tickers. */
data class CotahistSession(val date: LocalDate, val closes: Map<String, BigDecimal>)

/**
 * INV-BR-39 / INV-BR-42. Streams a COTAHIST ZIP (daily `_D` or monthly `_M`), keeps only [wanted] tickers in the
 * regular lot market (TPMERC 010), close = PREULT ÷ 100 ÷ FATCOT, grouped by session date.
 * Throws [InvalidSourceData] when the trailer count does not match. Prices ≤ 0 are dropped (the previous close stays).
 * Layout verified in docs/decisions/p3-sources.md. Returns the header date (the session, or the month's last day) and the sessions.
 */
fun parseCotahistSessions(zip: InputStream, wanted: Set<String>): Pair<LocalDate, List<CotahistSession>> {
    val reader = firstEntry(zip).bufferedReader(Charsets.ISO_8859_1)
    var header: LocalDate? = null
    var details = 0L
    var trailer: Long? = null
    val byDate = java.util.TreeMap<LocalDate, HashMap<String, BigDecimal>>()
    reader.forEachLine { line ->
        when {
            line.startsWith("01") -> {
                details++
                if (line.length < 217) throw InvalidSourceData("registro curto")
                val ticker = line.substring(12, 24).trim()
                if (line.substring(24, 27) == "010" && ticker in wanted) {
                    val d = LocalDate.parse(line.substring(2, 10), B3_DATE)
                    val preult = BigDecimal(line.substring(108, 121)).movePointLeft(2)
                    val fatcot = BigDecimal(line.substring(210, 217))
                    if (preult.signum() > 0 && fatcot.signum() > 0) {
                        byDate.getOrPut(d) { HashMap() }[ticker] = preult.divide(fatcot, java.math.MathContext.DECIMAL128).stripTrailingZeros()
                    }
                }
            }
            line.startsWith("00") -> header = LocalDate.parse(line.substring(23, 31), B3_DATE)
            line.startsWith("99") -> trailer = line.substring(31, 42).toLong()
        }
    }
    // daily files count detail records; monthly files also count the header and the trailer (verified 16/12/2026)
    if (trailer != details && trailer != details + 2) throw InvalidSourceData("trailer $trailer ≠ $details registros")
    return (header ?: throw InvalidSourceData("sem data")) to byDate.map { (d, m) -> CotahistSession(d, m) }
}

/** A daily file: one session, dated by the header. */
fun parseCotahist(zip: InputStream, wanted: Set<String>): CotahistSession {
    val (date, sessions) = parseCotahistSessions(zip, wanted)
    return CotahistSession(date, sessions.firstOrNull { it.date == date }?.closes.orEmpty())
}

/**
 * SGS series as (date, value). For 195 (poupança) the key is `dataFim`, the anniversary that receives the yield.
 * Non-finite or unparsable values are dropped (INV-BR-42).
 */
fun parseSgs(json: String, keyByDataFim: Boolean = false): List<Pair<LocalDate, BigDecimal>> =
    Json.parseToJsonElement(json).jsonArray.mapNotNull { el ->
        val o = el.jsonObject
        val key = if (keyByDataFim) o["dataFim"] else o["data"]
        val d = key?.jsonPrimitive?.content?.let { runCatching { LocalDate.parse(it, BR_DATE) }.getOrNull() }
        val v = o["valor"]?.jsonPrimitive?.content?.toBigDecimalOrNull()
        if (d != null && v != null) d to v else null
    }

/** One quota per (CNPJ digits, date); [estimado] when only subclass rows existed (INV-OQ-20). */
data class FundQuotaRow(val cnpj: String, val date: LocalDate, val quota: BigDecimal, val estimado: Boolean)

/**
 * CVM Informe Diário (INV-BR-44): streams the monthly ZIP and keeps only [wantedCnpjs] (14 digits).
 * Columns are found by name (§15 risk: CVM 175 layout changes). Prefers the class row (no ID_SUBCLASSE).
 */
fun parseCvmInformeDiario(zip: InputStream, wantedCnpjs: Set<String>): List<FundQuotaRow> {
    val reader = firstEntry(zip).bufferedReader(Charsets.ISO_8859_1)
    val header = reader.readLine()?.split(';') ?: throw InvalidSourceData("sem cabeçalho")
    fun col(name: String) = header.indexOf(name).also { if (it < 0) throw InvalidSourceData("coluna $name ausente") }
    val cCnpj = header.indexOf("CNPJ_FUNDO_CLASSE").takeIf { it >= 0 } ?: col("CNPJ_FUNDO")
    val cSub = header.indexOf("ID_SUBCLASSE")
    val cDate = col("DT_COMPTC")
    val cQuota = col("VL_QUOTA")
    // key (cnpj, date) → (quota, fromSubclass)
    val best = LinkedHashMap<Pair<String, LocalDate>, Pair<BigDecimal, Boolean>>()
    reader.forEachLine { line ->
        val c = line.split(';')
        if (c.size <= maxOf(cCnpj, cDate, cQuota)) return@forEachLine
        val cnpj = c[cCnpj].filter(Char::isDigit)
        if (cnpj !in wantedCnpjs) return@forEachLine
        val date = runCatching { LocalDate.parse(c[cDate]) }.getOrNull() ?: return@forEachLine
        val quota = c[cQuota].toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return@forEachLine
        val sub = cSub >= 0 && c[cSub].isNotBlank()
        val key = cnpj to date
        val prev = best[key]
        if (prev == null || (prev.second && !sub)) best[key] = quota to sub
    }
    return best.map { (k, v) -> FundQuotaRow(k.first, k.second, v.first, v.second) }
}

/** Mercado Bitcoin v4 tickers: pair → (last price in R$, quote instant). Unknown pairs are simply absent. */
fun parseMercadoBitcoin(json: String): Map<String, Pair<BigDecimal, Instant>> =
    Json.parseToJsonElement(json).jsonArray.mapNotNull { el ->
        val o = el.jsonObject
        val pair = o["pair"]?.jsonPrimitive?.content ?: return@mapNotNull null
        val last = o["last"]?.jsonPrimitive?.content?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return@mapNotNull null
        val at = o["date"]?.jsonPrimitive?.content?.toLongOrNull()?.let(Instant::ofEpochSecond) ?: return@mapNotNull null
        pair to (last to at)
    }.toMap()

internal fun LocalDate.br(): String = format(BR_DATE)
internal fun LocalDate.cotahistName(): String = "COTAHIST_D" + format(DateTimeFormatter.ofPattern("ddMMyyyy")) + ".ZIP"
internal fun java.time.YearMonth.cotahistMonthName(): String = "COTAHIST_M" + format(DateTimeFormatter.ofPattern("MMyyyy")) + ".ZIP"
internal val CENT = HUNDRED
