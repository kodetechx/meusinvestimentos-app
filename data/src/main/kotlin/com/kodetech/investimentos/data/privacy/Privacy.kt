package com.kodetech.investimentos.data.privacy

import android.content.Context
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.security.DatabaseKey
import java.io.File
import java.time.Clock
import java.time.Instant

/** INV-BR-55: removes the database, its key, settings, caches and every app file. */
object DataWipe {
    fun run(context: Context, db: AppDatabase?) {
        db?.close()
        context.deleteDatabase(AppDatabase.FILE)
        // the wrapped key file goes first; without it the database is unreadable even if the Keystore entry lingers
        runCatching { DatabaseKey(context).destroy() }
        listOf(context.filesDir, context.noBackupFilesDir, context.cacheDir).forEach { dir ->
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
}

/**
 * INV-BR-54 / INV-BR-58: the app's own error log. Only the error type, the place (screen or provider) and the time;
 * never messages, which could carry amounts or names. Last 500 lines, on the phone only.
 */
class ErrorLog(private val file: File, private val clock: Clock) {
    @Synchronized
    fun record(where: String, e: Throwable) {
        val line = "${Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.SECONDS)} $where ${e.javaClass.name}"
        val lines = (if (file.exists()) file.readLines() else emptyList()) + line
        file.parentFile?.mkdirs()
        file.writeText(lines.takeLast(MAX).joinToString("\n", postfix = "\n"))
    }

    fun text(): String = if (file.exists()) file.readText() else ""

    companion object { const val MAX = 500 }
}
