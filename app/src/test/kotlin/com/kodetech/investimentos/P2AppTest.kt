package com.kodetech.investimentos

import android.app.Activity
import android.view.WindowManager
import com.kodetech.investimentos.domain.assets.Asset
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.domain.entries.Entry
import com.kodetech.investimentos.domain.entries.EntryType
import com.kodetech.investimentos.ui.historico.HistoryFilter
import com.kodetech.investimentos.ui.historico.filterHistory
import com.kodetech.investimentos.ui.lock.applyScreenProtection
import com.kodetech.investimentos.ui.lock.shouldRelock
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P2AppTest {
    @Test fun `INV-T-12-01 relock only after the delay`() {
        val t0 = 1_000_000L
        assertFalse(shouldRelock(t0, t0 + 30_000, 1))
        assertTrue(shouldRelock(t0, t0 + 90_000, 1))
        assertTrue(shouldRelock(t0, t0 + 1, 0))
        assertTrue(shouldRelock(t0, t0, 0))
        // a counter that went back (or a stale value) must relock, never skip the lock
        assertTrue(shouldRelock(t0, t0 - 3_600_000, 0))
        assertTrue(shouldRelock(t0, t0 - 1, 5))
        // shortcut: "no portfolio content composed before success" is structural (MainActivity shows only LockScreen); a Compose UI test comes in P10.
    }

    @Test fun `INV-T-13-01 FLAG_SECURE follows the setting`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        applyScreenProtection(activity.window, true)
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        applyScreenProtection(activity.window, false)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Test fun `INV-T-P2-01 history filters on 1000 entries under 200 ms`() {
        val assets = (1..30).map { Asset("a$it", AssetClass.entries[it % AssetClass.entries.size], "Ativo $it", "AT$it") }.associateBy { it.id }
        val start = LocalDate.of(2025, 1, 1)
        val entries = (0 until 1000).map {
            Entry("e$it", "a${it % 30 + 1}", start.plusDays(it.toLong() / 2), EntryType.APLICACAO, BigDecimal(100 + it))
        }.reversed()
        filterHistory(entries, assets, HistoryFilter()) // warm-up
        val t = System.nanoTime()
        val r = filterHistory(entries, assets, HistoryFilter(query = "ativo 1", month = YearMonth.of(2025, 6)))
        val ms = (System.nanoTime() - t) / 1_000_000
        assertTrue(ms < 200, "took $ms ms")
        assertTrue(r.values.flatten().all { it.asset.nome.startsWith("Ativo 1") })
        // shortcut: scrolling without dropped frames is checked on the reference device (manual, P2 acceptance).
    }
}
