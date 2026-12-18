package com.kodetech.investimentos.ui.lock

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.kodetech.investimentos.R
import com.kodetech.investimentos.ui.common.AppMark
import com.kodetech.investimentos.ui.common.ButtonHeight
import com.kodetech.investimentos.ui.common.contentWidth

/**
 * INV-BR-12: relock when the app stayed in the background at least [relockMinutes] (0 = always).
 * Times come from the boot counter; a negative gap (clock went back) relocks too.
 */
fun shouldRelock(backgroundAtMillis: Long, nowMillis: Long, relockMinutes: Int): Boolean =
    nowMillis - backgroundAtMillis !in 0 until relockMinutes * 60_000L

/** BIOMETRIC_STRONG with DEVICE_CREDENTIAL is not supported before API 30. */
val LOCK_AUTHENTICATORS: Int =
    if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

fun canLock(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(LOCK_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit, onEnd: () -> Unit) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onSuccess(); onEnd() }
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onEnd()
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.bloqueio_titulo))
            .setAllowedAuthenticators(LOCK_AUTHENTICATORS)
            .build(),
    )
}

/** INV-BR-13. */
fun applyScreenProtection(window: Window, on: Boolean) {
    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
}

/** INV-RF02.2: app icon and "Desbloquear"; nothing of the portfolio is composed behind it. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppMark()
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Button(onClick = onUnlock, Modifier.contentWidth().heightIn(min = ButtonHeight)) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.desbloquear))
            }
        }
    }
}
