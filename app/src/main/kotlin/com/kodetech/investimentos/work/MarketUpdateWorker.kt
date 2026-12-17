package com.kodetech.investimentos.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kodetech.investimentos.InvestimentosApp
import com.kodetech.investimentos.domain.calendar.BRASILIA
import com.kodetech.investimentos.domain.portfolio.MarketSchedule
import java.time.Clock
import java.time.Duration
import java.time.ZonedDateTime

/**
 * INV-BR-39/40: runs at 21:30, 23:30 and 07:00 (Brasília); each run only fetches what is still pending
 * for the reference date. When the user holds nothing it stops rescheduling (INV-BR-44a).
 */
class MarketUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as InvestimentosApp
        // an unexpected error must not end the daily chain: the next run is scheduled anyway
        val report = try { app.updateMarket() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            app.errorLog.record("atualizacao", e)
            schedule(applicationContext, app.clock)
            return Result.success()
        }
        if (report.sources.isNotEmpty()) schedule(applicationContext, app.clock)
        return Result.success()
    }

    companion object {
        private const val NAME = "market-daily"

        fun schedule(context: Context, clock: Clock) {
            val now = ZonedDateTime.now(clock).withZoneSameInstant(BRASILIA)
            val delay = Duration.between(now, MarketSchedule.nextRun(now))
            val req = OneTimeWorkRequestBuilder<MarketUpdateWorker>()
                .setInitialDelay(delay)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
