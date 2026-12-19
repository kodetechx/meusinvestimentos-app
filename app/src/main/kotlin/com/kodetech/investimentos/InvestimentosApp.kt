package com.kodetech.investimentos

import android.app.Application
import android.net.ConnectivityManager
import com.kodetech.investimentos.data.MarketRepository
import com.kodetech.investimentos.export.ExportFiles
import com.kodetech.investimentos.data.privacy.DataWipe
import com.kodetech.investimentos.data.privacy.ErrorLog
import com.kodetech.investimentos.ui.carteira.portfolioState
import com.kodetech.investimentos.widget.WidgetSnapshot
import com.kodetech.investimentos.widget.WidgetUpdater
import com.kodetech.investimentos.domain.calendar.today
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import com.kodetech.investimentos.data.PortfolioRepository
import com.kodetech.investimentos.data.SettingsRepository
import com.kodetech.investimentos.data.db.AppDatabase
import com.kodetech.investimentos.data.market.DailyUpdate
import com.kodetech.investimentos.data.market.UpdateReport
import com.kodetech.investimentos.data.market.marketHttpClient
import com.kodetech.investimentos.data.security.DatabaseKey
import com.kodetech.investimentos.domain.calendar.BusinessCalendar
import com.kodetech.investimentos.work.MarketUpdateWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock

/** Manual dependency container (INV-R1: no DI framework). */
open class InvestimentosApp : Application() {
    open val clock: Clock = Clock.systemUTC()
    val calendar = BusinessCalendar()
    open val database: AppDatabase by lazy { AppDatabase.open(this, DatabaseKey(this).getOrCreate()).also { databaseOpened = true } }
    val portfolio: PortfolioRepository by lazy { PortfolioRepository(database, clock) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val market: MarketRepository by lazy { MarketRepository(database) }
    val exportFiles: ExportFiles by lazy { ExportFiles(cacheDir, clock) }
    val errorLog: ErrorLog by lazy { ErrorLog(java.io.File(filesDir, "erros.log"), clock) }
    private var databaseOpened = false
    val scope = CoroutineScope(SupervisorJob())

    val dailyUpdate: DailyUpdate by lazy {
        DailyUpdate(database, marketHttpClient(), calendar, clock, fundDownloadAllowed = {
            isUnmetered() || settings.settings.first().fundsOnMobile
        })
    }
    private val updateLock = Mutex()

    /** Runs whatever is still pending for the day (INV-BR-40); serialized so the worker and the UI never overlap. */
    suspend fun updateMarket(): UpdateReport = updateLock.withLock {
        // demo data: nothing to fetch, real prices would mix into the synthetic history
        if (settings.settings.first().demo) UpdateReport(today(clock), emptyMap(), 0) else dailyUpdate.run()
    }

    /** INV-BR-34 "Completar histórico" (user tap, unmetered only). */
    suspend fun completeHistory(): DailyUpdate.Completion = updateLock.withLock {
        if (settings.settings.first().demo) DailyUpdate.Completion.Done(emptyList()) else dailyUpdate.completeHistory(isUnmetered())
    }

    fun isUnmetered(): Boolean = !getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    override fun onCreate() {
        super.onCreate()
        // INV-BR-54: a crash leaves only its type in the local log, then the system handles it as usual
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { errorLog.record("falha", e) }
            previous?.uncaughtException(t, e)
        }
        // INV-BR-50: shared files never outlive the next start
        runCatching { exportFiles.cleanup(all = true) }
        // INV-BR-40: if the phone was off or the run did not happen, the update runs when the app opens
        scope.launch { runCatching { updateMarket() }.onSuccess { if (it.sources.isNotEmpty()) scheduleMarketUpdate() } }
        if (WidgetUpdater.ids(this).isNotEmpty()) startWidgetFeed()
    }

    fun scheduleMarketUpdate() = MarketUpdateWorker.schedule(this, clock)

    private var widgetFeed: kotlinx.coroutines.Job? = null

    /** The widget follows every entry, price and setting change while the process lives (INV-T-46-01: within 5 s). Only runs once a widget is placed. */
    @Synchronized
    fun startWidgetFeed() {
        if (widgetFeed?.isActive == true) return
        widgetFeed = scope.launch {
            runCatching {
                combine(portfolio.assets, portfolio.entries, market.marketData, settings.settings) { _, _, _, _ -> }
                    .collectLatest { delay(300); runCatching { refreshWidgets() } }
            }
        }
    }

    /**
     * INV-BR-55 "Apagar todos os dados": stops background work, clears the widget, deletes everything
     * and restarts the process, which opens on onboarding.
     */
    suspend fun wipeAll() {
        widgetFeed?.cancel()
        androidx.work.WorkManager.getInstance(this).cancelAllWork().result.get()
        WidgetUpdater.push(this, null, com.kodetech.investimentos.data.ThemeMode.SISTEMA)
        settings.clear()
        DataWipe.run(this, if (databaseOpened) database else null)
    }

    /** INV-BR-46: recompute the widget from the database and push it. */
    suspend fun refreshWidgets() {
        if (WidgetUpdater.ids(this).isEmpty()) return
        val s = settings.settings.first()
        val snap = withContext(Dispatchers.Default) {
            WidgetSnapshot.of(portfolioState(portfolio.assets.first(), portfolio.entries.first(), market.marketData.first(), today(clock), calendar), s)
        }
        WidgetUpdater.push(this, snap, s.theme)
    }
}
