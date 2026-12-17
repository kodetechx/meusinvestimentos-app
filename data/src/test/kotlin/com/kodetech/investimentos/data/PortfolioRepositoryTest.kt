package com.kodetech.investimentos.data

import androidx.test.core.app.ApplicationProvider
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.assets.Indexador
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryError
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.domain.valuation.VariableIncome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PortfolioRepositoryTest {
    private val db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val repo = PortfolioRepository(db, Clock.fixed(Instant.parse("2026-12-16T15:00:00Z"), ZoneOffset.UTC))
    private val knri = Asset("a1", AssetClass.FII, "KNRI11", "KNRI11")

    @After fun close() = db.close()

    private fun e(id: String, day: Int, tipo: EntryType, qtd: String, valor: String) =
        Entry(id, "a1", LocalDate.of(2026, 12, day), tipo, BigDecimal(valor), BigDecimal(qtd), BigDecimal("150"))

    @Test fun `INV-T-15-02 deleting the purchase a later sale needs is refused`() = runBlocking {
        assertNull(repo.save(knri, e("buy", 1, EntryType.COMPRA, "10", "1500")).error)
        assertNull(repo.save(knri, e("sell", 10, EntryType.VENDA, "8", "1200")).error)
        val (err, deleted) = repo.delete("buy")
        assertIs<EntryError.BreaksLaterSale>(err)
        assertEquals("sell", err.sale.id)
        assertNull(deleted)
        assertEquals(2, repo.entries.first().size)
    }

    @Test fun `INV-T-15-01 overselling refused by the repository`() = runBlocking {
        repo.save(knri, e("buy", 1, EntryType.COMPRA, "10", "1500"))
        val r = repo.save(knri, e("sell", 5, EntryType.VENDA, "12", "1800"))
        assertEquals(EntryError.Oversold(BigDecimal("10"), LocalDate.of(2026, 12, 5)), r.error)
    }

    @Test fun `INV-T-15-01 a withdrawal larger than the estimated value is refused`() = runBlocking {
        val cdb = Asset("c1", AssetClass.CDB_LC, "CDB Exemplo", "CDBEX", Indexador.CDI, BigDecimal("110"))
        fun flow(id: String, day: Int, tipo: EntryType, valor: String) = Entry(id, "c1", LocalDate.of(2026, 12, day), tipo, BigDecimal(valor))
        assertNull(repo.save(cdb, flow("apl", 1, EntryType.APLICACAO, "1000")).error)
        // no CDI stored yet: the estimate is the applied amount
        val r = repo.save(cdb, flow("res", 10, EntryType.RESGATE, "10000"))
        assertEquals(EntryError.OverWithdrawn(BigDecimal("1000.00"), LocalDate.of(2026, 12, 10)), r.error)
        assertEquals(1, repo.entries.first().size)
        assertNull(repo.save(cdb, flow("res", 10, EntryType.RESGATE, "400")).error)
        // editing it upwards is checked again, against the value without itself
        assertIs<EntryError.OverWithdrawn>(repo.save(cdb, flow("res", 10, EntryType.RESGATE, "1000.01")).error)
        Unit
    }

    @Test fun `INV-T-17-01 undo restores the entry, its id and totals`() = runBlocking {
        repo.save(knri, e("buy", 1, EntryType.COMPRA, "10", "1500"))
        val original = repo.entry("buy")!!
        val (_, deleted) = repo.delete("buy")
        assertEquals(0, repo.entries.first().size)
        repo.restore(deleted!!)
        val back = repo.entry("buy")!!
        assertEquals(original, back)
        assertEquals(0, BigDecimal("1500").compareTo(VariableIncome.position(repo.entries.first()).custo))
    }

    @Test fun `INV-T-03-01 editing a purchase updates what every screen reads`() = runBlocking {
        repo.save(knri, e("buy", 1, EntryType.COMPRA, "10", "1500"))
        assertEquals(0, BigDecimal("10").compareTo(VariableIncome.position(repo.entries.first()).qtd))
        repo.save(knri, e("buy", 1, EntryType.COMPRA, "12", "1800").copy(criadoEm = repo.entry("buy")!!.criadoEm))
        assertEquals(0, BigDecimal("12").compareTo(VariableIncome.position(repo.entries.first()).qtd))
        assertEquals(1, repo.entries.first().size)
    }

    @Test fun `INV-T-15-01 a sale on the same day as the purchase sees the purchase`() = runBlocking {
        var t = Instant.parse("2026-12-16T15:00:00Z")
        val ticking = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId?) = this
            override fun instant(): Instant = t.also { t = t.plusSeconds(1) }
        }
        val r = PortfolioRepository(db, ticking)
        assertNull(r.save(knri, e("buy", 16, EntryType.COMPRA, "10", "1500")).error)
        assertEquals(
            EntryError.Oversold(BigDecimal("10"), LocalDate.of(2026, 12, 16)),
            r.save(knri, e("sell", 16, EntryType.VENDA, "12", "1800")).error,
        )
        assertNull(r.save(knri, e("sell", 16, EntryType.VENDA, "8", "1200")).error)
    }

    @Test fun `INV-T-14-01 a future date is refused by the repository`() = runBlocking {
        assertEquals(EntryError.FutureDate, repo.save(knri, e("buy", 17, EntryType.COMPRA, "1", "150")).error)
    }

    @Test fun `same class and code reuse the existing asset`() = runBlocking {
        repo.save(knri, e("b1", 1, EntryType.COMPRA, "1", "150"))
        val r = repo.save(knri.copy(id = "other"), e("b2", 2, EntryType.COMPRA, "1", "150"))
        assertEquals("a1", r.asset!!.id)
        assertEquals(1, repo.assets.first().size)
    }
}
