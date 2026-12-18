package com.kodetech.investimentos

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** INV-BR-12: a screen recreation (night mode, font size) is not leaving the app; going to the background still is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class LockRecreateTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test fun `unlocked stays unlocked across a recreation, and relocks after the background`() {
        runBlocking { ApplicationProvider.getApplicationContext<TestApp>().settings.run { setOnboardingDone(); setLock(true); setRelockMinutes(0) } }
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            compose.waitUntil(10_000) { shown("Desbloquear") }
            s.onActivity { ViewModelProvider(it)[LockState::class.java].locked = false } // what a successful biometric does
            compose.waitUntil(10_000) { shown("Cotações") }

            s.recreate()
            compose.waitUntil(10_000) { shown("Cotações") }
            check(!shown("Desbloquear")) { "a recreation must not lock the app" }

            s.moveToState(Lifecycle.State.CREATED) // to the background ("bloquear sempre")
            s.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(10_000) { shown("Desbloquear") }
        }
    }
}
