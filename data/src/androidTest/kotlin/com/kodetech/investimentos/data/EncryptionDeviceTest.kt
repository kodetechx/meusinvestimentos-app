package com.kodetech.investimentos.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.security.DatabaseKey
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** INV-T-05-01 (no spaces in names: Android 8 cannot load them), the half Robolectric cannot run: the database file on the device is unreadable without its key. */
@RunWith(AndroidJUnit4::class)
class EncryptionDeviceTest {
    @Test fun databaseFileIsEncryptedAndReopens() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.deleteDatabase(AppDatabase.FILE)
        val db = AppDatabase.open(ctx, DatabaseKey(ctx).getOrCreate())
        val name = "Ativo Secreto Exemplo"
        assertNull(PortfolioRepository(db, Clock.systemUTC()).save(
            Asset("x", AssetClass.ACOES, name, "SECR3"),
            Entry("e", "x", LocalDate.now().minusDays(1), EntryType.COMPRA, BigDecimal("100"), BigDecimal("1"), BigDecimal("100")),
        ).error)
        db.close()

        val bytes = ctx.getDatabasePath(AppDatabase.FILE).readBytes()
        // a plain SQLite file starts with this header; an encrypted one is random-looking from byte 0
        assertFalse(String(bytes, 0, 15, Charsets.US_ASCII) == "SQLite format 3", "the database file is not encrypted")
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains(name), "an asset name is readable in the file")
        // the wrapped key opens it again (a cold start)
        val again = AppDatabase.open(ctx, DatabaseKey(ctx).getOrCreate())
        assertTrue(again.assets().all().any { it.nome == name })
        again.close()
        ctx.deleteDatabase(AppDatabase.FILE)
        Unit
    }
}
