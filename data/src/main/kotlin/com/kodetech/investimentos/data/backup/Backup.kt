package com.kodetech.investimentos.data.backup

import androidx.room.withTransaction
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.ThemeMode
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.db.AssetEntity
import com.kodetech.investimentos.data.db.EntryEntity
import com.kodetech.investimentos.data.db.FundQuotaEntity
import com.kodetech.investimentos.data.db.IndicatorHistoryEntity
import com.kodetech.investimentos.data.db.PriceHistoryEntity
import com.kodetech.investimentos.data.toDomain
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.entries.EventKind
import com.kodetech.investimentos.domain.entries.validateEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Everything a backup holds (INV-BR-51: all entities and settings). */
data class BackupContent(
    val createdAt: Instant,
    val assets: List<AssetEntity>,
    val entries: List<EntryEntity>,
    val prices: List<PriceHistoryEntity>,
    val indicators: List<IndicatorHistoryEntity>,
    val quotas: List<FundQuotaEntity>,
    val settings: Settings,
) {
    /** INV-BR-52: "142 lançamentos, 18 ativos, até 15/12/2026". */
    val lastEntryDate: LocalDate? get() = entries.maxOfOrNull { it.data }
}

sealed interface RestoreError {
    data object WrongPassphrase : RestoreError
    /** Not a backup of this app, truncated or corrupted. */
    data object Invalid : RestoreError
}

class BackupException(val error: RestoreError) : Exception(error.toString())

/**
 * `.mibackup` format: "MIBACKUP" · version (1 byte) · PBKDF2 iterations (int32) · salt (16) · GCM IV (12) · ciphertext.
 * The header is authenticated as AAD. Plaintext is gzip(JSON).
 */
object BackupCodec {
    private val MAGIC = "MIBACKUP".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    const val ITERATIONS = 600_000
    const val MIN_PASSPHRASE = 8
    private const val HEADER = 8 + 1 + 4 + 16 + 12

    private fun key(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(json: String, passphrase: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        require(passphrase.size >= MIN_PASSPHRASE)
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(VERSION).putInt(iterations).put(salt).put(iv).array()
        val plain = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toByteArray(Charsets.UTF_8)) } }.toByteArray()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv))
        c.updateAAD(header)
        return header + c.doFinal(plain)
    }

    /** Throws [BackupException]. */
    fun decrypt(bytes: ByteArray, passphrase: CharArray): String {
        if (bytes.size <= HEADER + 16 || !bytes.copyOfRange(0, 8).contentEquals(MAGIC) || bytes[8] != VERSION) throw BackupException(RestoreError.Invalid)
        val b = ByteBuffer.wrap(bytes, 9, HEADER - 9)
        val iterations = b.int
        if (iterations < 100_000 || iterations > 10_000_000) throw BackupException(RestoreError.Invalid)
        val salt = ByteArray(16).also { b.get(it) }
        val iv = ByteArray(12).also { b.get(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv))
        c.updateAAD(bytes, 0, HEADER)
        val plain = try {
            c.doFinal(bytes, HEADER, bytes.size - HEADER)
        } catch (_: AEADBadTagException) {
            // a wrong passphrase and a tampered/truncated body are indistinguishable under GCM
            throw BackupException(RestoreError.WrongPassphrase)
        }
        return try {
            GZIPInputStream(ByteArrayInputStream(plain)).readBytes().toString(Charsets.UTF_8)
        } catch (_: Exception) {
            throw BackupException(RestoreError.Invalid)
        }
    }

    // --- JSON mapping (explicit, so the file format does not change when a class is renamed) ---

    private fun bd(v: BigDecimal?): JsonElement = v?.let { JsonPrimitive(it.toPlainString()) } ?: JsonNull
    private fun str(v: String?): JsonElement = v?.let(::JsonPrimitive) ?: JsonNull
    private fun JsonObject.s(k: String): String = getValue(k).jsonPrimitive.content
    private fun JsonObject.sn(k: String): String? = get(k)?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun JsonObject.bd(k: String): BigDecimal = BigDecimal(s(k))
    private fun JsonObject.bdn(k: String): BigDecimal? = sn(k)?.let(::BigDecimal)
    private fun JsonObject.d(k: String): LocalDate = LocalDate.parse(s(k))
    private fun JsonObject.dn(k: String): LocalDate? = sn(k)?.let(LocalDate::parse)
    private fun JsonObject.t(k: String): Instant = Instant.ofEpochMilli(getValue(k).jsonPrimitive.long)
    private fun JsonObject.b(k: String): Boolean = getValue(k).jsonPrimitive.booleanOrNull ?: error(k)

    fun toJson(c: BackupContent): String = buildJsonObject {
        put("format", 1)
        put("createdAt", c.createdAt.toEpochMilli())
        put("assets", buildJsonArray {
            c.assets.forEach { a -> add(buildJsonObject {
                put("id", a.id); put("classe", a.classe); put("nome", a.nome); put("codigo", a.codigo); put("indexador", str(a.indexador))
                put("taxa", bd(a.taxa)); put("vencimento", str(a.vencimento?.toString())); put("emissor", str(a.emissor)); put("cupom", a.cupom)
                put("perfil", str(a.incomeProfileOverride)); put("notes", str(a.notes)); put("arquivado", a.arquivado)
                put("criadoEm", a.criadoEm.toEpochMilli()); put("atualizadoEm", a.atualizadoEm.toEpochMilli())
            }) }
        })
        put("entries", buildJsonArray {
            c.entries.forEach { e -> add(buildJsonObject {
                put("id", e.id); put("assetId", e.assetId); put("data", e.data.toString()); put("tipo", e.tipo)
                put("subtipoProvento", str(e.subtipoProvento)); put("subtipoEvento", str(e.subtipoEvento)); put("fator", bd(e.fator))
                put("quantidade", bd(e.quantidade)); put("preco", bd(e.preco)); put("valor", bd(e.valor)); put("custos", bd(e.custos))
                put("notes", str(e.notes)); put("origem", e.origem); put("criadoEm", e.criadoEm.toEpochMilli()); put("atualizadoEm", e.atualizadoEm.toEpochMilli())
            }) }
        })
        put("prices", buildJsonArray {
            c.prices.forEach { p -> add(buildJsonObject {
                put("symbol", p.symbol); put("source", p.source); put("date", p.date.toString()); put("close", bd(p.close)); put("fetchedAt", p.fetchedAt.toEpochMilli())
            }) }
        })
        put("indicators", buildJsonArray {
            c.indicators.forEach { i -> add(buildJsonObject {
                put("code", i.code); put("refDate", i.refDate.toString()); put("value", bd(i.value)); put("fetchedAt", i.fetchedAt.toEpochMilli())
            }) }
        })
        put("quotas", buildJsonArray {
            c.quotas.forEach { q -> add(buildJsonObject {
                put("cnpj", q.cnpj); put("date", q.date.toString()); put("quota", bd(q.quota)); put("estimado", q.estimado)
            }) }
        })
        put("settings", buildJsonObject {
            val st = c.settings
            put("lockEnabled", st.lockEnabled); put("relockMinutes", st.relockMinutes); put("screenProtection", st.screenProtection)
            put("theme", st.theme.name); put("fundsOnMobile", st.fundsOnMobile); put("discreet", st.discreet); put("widgetValues", st.widgetValues)
            put("incomeDismissed", JsonArray(st.incomeDismissed.map(::JsonPrimitive)))
        })
    }.toString()

    /** The fields the screens and the valuation need for each type. */
    private fun complete(e: Entry): Boolean = when (e.tipo) {
        EntryType.COMPRA, EntryType.VENDA -> e.quantidade != null && e.preco != null
        EntryType.EVENTO -> when (e.subtipoEvento) {
            null -> false
            EventKind.BONIFICACAO -> e.quantidade != null
            else -> e.fator != null
        }
        else -> true
    }

    /** Parses and validates every record (INV-BR-52); throws [BackupException] with [RestoreError.Invalid]. */
    fun fromJson(json: String): BackupContent = try {
        val o = Json.parseToJsonElement(json).jsonObject
        if (o.getValue("format").jsonPrimitive.int != 1) throw BackupException(RestoreError.Invalid)
        val assets = o.getValue("assets").jsonArray.map { it.jsonObject }.map { a ->
            AssetEntity(a.s("id"), a.s("classe"), a.s("nome"), a.s("codigo"), a.sn("indexador"), a.bdn("taxa"), a.dn("vencimento"), a.sn("emissor"),
                a.s("cupom"), a.sn("perfil"), a.sn("notes"), a.b("arquivado"), a.t("criadoEm"), a.t("atualizadoEm"))
        }
        val entries = o.getValue("entries").jsonArray.map { it.jsonObject }.map { e ->
            EntryEntity(e.s("id"), e.s("assetId"), e.d("data"), e.s("tipo"), e.sn("subtipoProvento"), e.sn("subtipoEvento"), e.bdn("fator"),
                e.bdn("quantidade"), e.bdn("preco"), e.bd("valor"), e.bdn("custos"), e.sn("notes"), e.s("origem"), e.t("criadoEm"), e.t("atualizadoEm"))
        }
        val prices = o.getValue("prices").jsonArray.map { it.jsonObject }.map { p -> PriceHistoryEntity(p.s("symbol"), p.s("source"), p.d("date"), p.bd("close"), p.t("fetchedAt")) }
        val indicators = o.getValue("indicators").jsonArray.map { it.jsonObject }.map { i -> IndicatorHistoryEntity(i.s("code"), i.d("refDate"), i.bd("value"), i.t("fetchedAt")) }
        val quotas = o.getValue("quotas").jsonArray.map { it.jsonObject }.map { q -> FundQuotaEntity(q.s("cnpj"), q.d("date"), q.bd("quota"), q.b("estimado")) }
        val st = o.getValue("settings").jsonObject
        val settings = Settings(
            onboardingDone = true,
            lockEnabled = st.b("lockEnabled"),
            relockMinutes = st.getValue("relockMinutes").jsonPrimitive.int,
            screenProtection = st.b("screenProtection"),
            theme = ThemeMode.valueOf(st.s("theme")),
            fundsOnMobile = st.b("fundsOnMobile"),
            incomeDismissed = st.getValue("incomeDismissed").jsonArray.map { it.jsonPrimitive.content }.toSet(),
            discreet = st["discreet"]?.jsonPrimitive?.booleanOrNull ?: false,
            widgetValues = st["widgetValues"]?.jsonPrimitive?.booleanOrNull ?: true,
        )
        // referential integrity: every entry belongs to an asset in the file
        val ids = assets.map { it.id }.toSet()
        if (entries.any { it.assetId !in ids } || ids.size != assets.size) throw BackupException(RestoreError.Invalid)
        // every record must also be readable by this version: an unknown class or type (a newer app's backup) would
        // otherwise be restored and then crash every screen, after the old data was already replaced
        assets.forEach { it.toDomain() }
        entries.map { it.toDomain() }.forEach { e -> if (!complete(e) || validateEntry(e, LocalDate.MAX) != null) throw BackupException(RestoreError.Invalid) }
        BackupContent(Instant.ofEpochMilli(o.getValue("createdAt").jsonPrimitive.long), assets, entries, prices, indicators, quotas, settings)
    } catch (e: BackupException) {
        throw e
    } catch (_: Exception) {
        throw BackupException(RestoreError.Invalid)
    }
}

/** Reads and replaces the whole database; the replacement is one transaction (a failed restore changes nothing). */
class BackupRepository(private val db: AppDatabase) {
    suspend fun snapshot(settings: Settings, now: Instant): BackupContent = withContext(Dispatchers.IO) {
        db.withTransaction {
            val m = db.market()
            BackupContent(now, db.assets().all(), db.entries().all(), m.allPrices(), m.allIndicators(), m.allQuotas(), settings)
        }
    }

    suspend fun replaceAll(c: BackupContent) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val m = db.market()
            db.entries().deleteAll(); db.assets().deleteAll()
            m.deletePrices(); m.deleteIndicators(); m.deleteQuotas(); m.deleteLogs()
            db.assets().upsertAll(c.assets); db.entries().upsertAll(c.entries)
            m.upsertPrices(c.prices); m.upsertIndicators(c.indicators); m.upsertQuotas(c.quotas)
        }
    }
}
