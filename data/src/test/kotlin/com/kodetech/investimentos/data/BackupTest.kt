package com.kodetech.investimentos.data

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.backup.BackupCodec
import com.kodetech.investimentos.data.backup.BackupException
import com.kodetech.investimentos.data.backup.BackupRepository
import com.kodetech.investimentos.data.backup.RestoreError
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.db.IndicatorHistoryEntity
import com.kodetech.investimentos.data.db.PriceHistoryEntity
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val clock = TestClock(java.time.ZonedDateTime.of(2026, 12, 16, 12, 0, 0, 0, com.kodetech.investimentos.domain.calendar.BRASILIA))
    private val dbA = AppDatabase.inMemory(ctx)
    private val dbB = AppDatabase.inMemory(ctx)
    // fewer iterations keep the test fast; the format stores the count, so the code path is the same
    private val iterations = 100_000

    @After fun tearDown() { dbA.close(); dbB.close() }

    private suspend fun seed(db: AppDatabase) {
        val repo = PortfolioRepository(db, clock)
        val knri = Asset("k", AssetClass.FII, "Kinea Renda Imobiliária", "KNRI11")
        val cdb = Asset("c", AssetClass.CDB_LC, "CDB Banco Exemplo", "CDBEX", Indexador.CDI, BigDecimal("110"), LocalDate.of(2028, 1, 3))
        repo.save(knri, Entry("e1", "k", LocalDate.of(2026, 11, 3), EntryType.COMPRA, BigDecimal("1500"), BigDecimal("10"), BigDecimal("150")))
        clock.now = clock.now.plusSeconds(1)
        repo.save(cdb, Entry("e2", "c", LocalDate.of(2026, 12, 1), EntryType.APLICACAO, BigDecimal("1000.00")))
        db.market().upsertPrices(listOf(PriceHistoryEntity("KNRI11", "B3", LocalDate.of(2026, 12, 16), BigDecimal("147.39"), Instant.EPOCH)))
        db.market().upsertIndicators(listOf(IndicatorHistoryEntity("CDI_D", LocalDate.of(2026, 12, 1), BigDecimal("0.050788"), Instant.EPOCH)))
    }

    @Test fun `INV-T-51-01 no asset name in the bytes, identical data back, wrong passphrase changes nothing`() = runBlocking {
        seed(dbA)
        val snap = BackupRepository(dbA).snapshot(Settings(theme = ThemeMode.ESCURO), clock.instant())
        val bytes = BackupCodec.encrypt(BackupCodec.toJson(snap), "senha-forte-1".toCharArray(), iterations)
        val text = bytes.toString(Charsets.ISO_8859_1)
        listOf("Kinea", "KNRI11", "CDB Banco Exemplo", "1500", "147.39").forEach { assertFalse(it in text, it) }

        // wrong passphrase: refused, target untouched
        seed(dbB)
        val before = dbB.entries().all()
        val e = assertFailsWith<BackupException> { BackupCodec.decrypt(bytes, "senha-errada".toCharArray()) }
        assertEquals(RestoreError.WrongPassphrase, e.error)
        assertEquals(before, dbB.entries().all())

        // right passphrase: identical data
        val restored = BackupCodec.fromJson(BackupCodec.decrypt(bytes, "senha-forte-1".toCharArray()))
        assertEquals(2, restored.entries.size)
        assertEquals(LocalDate.of(2026, 12, 1), restored.lastEntryDate)
        assertEquals(ThemeMode.ESCURO, restored.settings.theme)
        BackupRepository(dbB).replaceAll(restored)
        assertEquals(dbA.assets().all().sortedBy { it.id }, dbB.assets().all().sortedBy { it.id })
        assertEquals(dbA.entries().all().sortedBy { it.id }, dbB.entries().all().sortedBy { it.id })
        assertEquals(dbA.market().allPrices(), dbB.market().allPrices())
        assertEquals(dbA.market().allIndicators(), dbB.market().allIndicators())
        // BigDecimal scale survives (1000.00 stays 1000.00)
        assertEquals("1000.00", dbB.entries().byId("e2")!!.valor.toPlainString())
    }

    @Test fun `INV-T-52-01 a truncated or foreign file is refused before any data is deleted`() = runBlocking {
        seed(dbA)
        val bytes = BackupCodec.encrypt(BackupCodec.toJson(BackupRepository(dbA).snapshot(Settings(), clock.instant())), "senha-forte-1".toCharArray(), iterations)
        seed(dbB)
        val before = dbB.entries().all()
        val truncated = bytes.copyOf(bytes.size - 40)
        assertFailsWith<BackupException> { BackupCodec.decrypt(truncated, "senha-forte-1".toCharArray()) }
        assertEquals(RestoreError.Invalid, assertFailsWith<BackupException> { BackupCodec.decrypt(bytes.copyOf(20), "senha-forte-1".toCharArray()) }.error)
        assertEquals(RestoreError.Invalid, assertFailsWith<BackupException> { BackupCodec.decrypt("not a backup at all, just text".toByteArray(), "x".repeat(8).toCharArray()) }.error)
        // valid crypto but broken content (entry pointing to a missing asset)
        val broken = BackupCodec.toJson(BackupRepository(dbA).snapshot(Settings(), clock.instant())).replace("\"assetId\":\"k\"", "\"assetId\":\"zzz\"")
        assertEquals(RestoreError.Invalid, assertFailsWith<BackupException> { BackupCodec.fromJson(broken) }.error)
        assertEquals(before, dbB.entries().all())
    }

    @Test fun `INV-T-52-01 a backup this version cannot read is refused, not restored and crashing later`() = runBlocking {
        seed(dbA)
        val json = BackupCodec.toJson(BackupRepository(dbA).snapshot(Settings(), clock.instant()))
        assertTrue("\"classe\":\"FII\"" in json && "\"quantidade\":\"10\"" in json, "fixture changed: update the replacements below")
        // a newer app's asset class, and a purchase without its quantity
        for (bad in listOf(json.replace("\"classe\":\"FII\"", "\"classe\":\"CLASSE_NOVA\""), json.replace("\"quantidade\":\"10\"", "\"quantidade\":null"))) {
            assertEquals(RestoreError.Invalid, assertFailsWith<BackupException> { BackupCodec.fromJson(bad) }.error)
        }
        BackupCodec.fromJson(json) // the untouched file still restores
        Unit
    }

    @Test fun `passphrase shorter than 8 is refused and the real iteration count is the default`() {
        assertFailsWith<IllegalArgumentException> { BackupCodec.encrypt("{}", "1234567".toCharArray(), iterations) }
        assertTrue(BackupCodec.ITERATIONS >= 600_000)
    }
}
