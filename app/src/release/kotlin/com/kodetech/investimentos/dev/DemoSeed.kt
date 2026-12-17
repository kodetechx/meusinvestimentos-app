package com.kodetech.investimentos.dev

import com.kodetech.investimentos.data.backup.BackupContent
import java.time.Instant
import java.time.LocalDate

/** §14.3: the demo seed never ships in release builds; the debug source set has the real one. */
object DemoSeed {
    const val available = false
    @Suppress("UNUSED_PARAMETER")
    fun content(today: LocalDate, now: Instant): BackupContent = error("no demo data in release builds")
}
