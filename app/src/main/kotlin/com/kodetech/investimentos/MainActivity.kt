package com.kodetech.investimentos

import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.kodetech.investimentos.data.Settings
import com.kodetech.investimentos.data.ThemeMode
import com.kodetech.investimentos.ui.lock.LockScreen
import com.kodetech.investimentos.ui.lock.applyScreenProtection
import com.kodetech.investimentos.ui.lock.authenticate
import com.kodetech.investimentos.ui.lock.canLock
import com.kodetech.investimentos.ui.lock.shouldRelock
import com.kodetech.investimentos.ui.onboarding.Onboarding
import com.kodetech.investimentos.ui.onboarding.StartAt
import com.kodetech.investimentos.ui.shell.AppShell
import com.kodetech.investimentos.ui.theme.InvestimentosTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val app get() = application as InvestimentosApp
    private var settings by mutableStateOf<Settings?>(null)
    // lives in a ViewModel: kept when the system recreates the screen (night mode, font size), dropped with the
    // process, so a cold start is still locked (INV-BR-12)
    private val lock by lazy { ViewModelProvider(this)[LockState::class.java] }
    private var locked: Boolean
        get() = lock.locked
        set(v) { lock.locked = v }

    private var startAt by mutableStateOf(StartAt.CARTEIRA)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyScreenProtection(window, true) // before settings load: secure by default
        enableEdgeToEdge()
        lifecycleScope.launch {
            app.settings.settings.collect {
                settings = it
                applyScreenProtection(window, it.screenProtection)
            }
        }
        setContent {
            val s = settings
            val dark = when (s?.theme) {
                ThemeMode.CLARO -> false
                ThemeMode.ESCURO -> true
                else -> isSystemInDarkTheme()
            }
            val scope = rememberCoroutineScope()
            InvestimentosTheme(dark = dark) {
                when {
                    s == null -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
                    !s.onboardingDone -> Onboarding(
                        lockAvailable = canLock(this),
                        onFinish = { lockOn, start ->
                            scope.launch {
                                app.settings.setLock(lockOn)
                                locked = false
                                startAt = start
                                app.settings.setOnboardingDone()
                            }
                        },
                    )
                    s.lockEnabled && locked -> LockScreen(onUnlock = ::unlock)
                    else -> AppShell(
                        app = app,
                        settings = s,
                        startAt = startAt,
                        onStartHandled = { startAt = StartAt.CARTEIRA },
                    )
                }
            }
        }
    }

    private fun unlock() {
        if (!canLock(this)) {
            // the device lock was removed: the app cannot authenticate, so it opens and says why
            Toast.makeText(this, R.string.bloqueio_indisponivel, Toast.LENGTH_LONG).show()
            locked = false
            return
        }
        lock.authInProgress = true
        authenticate(this, onSuccess = { locked = false }, onEnd = { lock.authInProgress = false })
    }

    override fun onStart() {
        super.onStart()
        val since = lock.backgroundAt ?: return
        val s = settings ?: return
        if (!lock.authInProgress && s.lockEnabled && shouldRelock(since, SystemClock.elapsedRealtime(), s.relockMinutes)) locked = true
        lock.backgroundAt = null // checked once per return, so a later recreation does not count this trip again
    }

    override fun onStop() {
        super.onStop()
        // boot counter, not the wall clock: changing the time in Settings must not skip the lock.
        // A recreation (night mode, font size) is not leaving the app.
        if (!lock.authInProgress && !isChangingConfigurations) lock.backgroundAt = SystemClock.elapsedRealtime()
    }
}

/** Lock state of [MainActivity] that must survive a screen recreation but not the process. */
class LockState : ViewModel() {
    /** Cold start counts as locked (INV-BR-12). */
    var locked by mutableStateOf(true)
    var backgroundAt: Long? = null
    var authInProgress = false
}
