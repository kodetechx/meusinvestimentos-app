package com.kodetech.investimentos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Axe-style scan over the Compose semantics tree (INV-T-P0-02). The ATF-based Compose check does not run
 * under Robolectric (a deliberately broken screen passed it), so these rules are checked directly.
 */
fun ComposeTestRule.accessibilityProblems(): List<String> =
    onAllNodes(hasClickAction()).fetchSemanticsNodes().mapNotNull { n -> problem(n)?.let { "$it: ${describe(n)}" } }

private fun problem(n: SemanticsNode): String? {
    val c = n.config
    val label = c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    // Only the label rule: Compose itself widens every clickable's touch area to 48 dp and gives toggles a state,
    // so size and state checks here could never fail. Contrast is covered by the token pairs (INV-T-61-01).
    if (c.getOrNull(SemanticsActions.OnClick) == null) return null
    if (label.all { it.isBlank() }) return "no label for TalkBack"
    // a label like "‹" or "+" is read out as a symbol name, which says nothing about what the button does
    return "label is only symbols".takeIf { label.none { l -> l.any(Char::isLetterOrDigit) } }
}

private fun describe(n: SemanticsNode) =
    (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()) ?: "node ${n.id}"

/** P0 protocol. The emulator install on API 26 and 36 stays in the manual script; this runs the same start on both levels. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], application = TestApp::class)
class P0ShellTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val tabs = listOf("Carteira", "Ativos", "Rendimentos", "Histórico", "Cotações")

    private fun openShell(): ActivityScenario<MainActivity> {
        runBlocking { ApplicationProvider.getApplicationContext<TestApp>().settings.run { setOnboardingDone(); setLock(false) } }
        return ActivityScenario.launch(MainActivity::class.java).also {
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("Cotações")).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    private fun tab(name: String) = compose.onNode(hasText(name) and hasClickAction())

    @Test fun `INV-T-P0-01 the app opens to the shell with every tab`() {
        openShell().use { tabs.forEach { tab(it).assertExists() } }
    }

    @Test fun `INV-T-P0-02 accessibility scan of the shell on every tab`() {
        openShell().use {
            val found = tabs.flatMap { t ->
                tab(t).performClick()
                compose.waitForIdle()
                compose.accessibilityProblems().map { "$t › $it" }
            }
            assertTrue(found.isEmpty(), found.joinToString("\n"))
        }
    }
}

/** The scan itself must catch what it claims to: a broken screen has to fail it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = TestApp::class)
class AccessibilityScanControlTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    @Test fun `INV-T-P0-02 the scan flags a missing label`() {
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(48.dp).clickable {})
                androidx.compose.material3.Text("Com rótulo", androidx.compose.ui.Modifier.clickable {})
                androidx.compose.material3.Text("‹", androidx.compose.ui.Modifier.clickable {})
            }
        }
        val found = compose.accessibilityProblems().sorted()
        assertEquals(2, found.size, found.toString())
        assertTrue(found[0] == "label is only symbols: ‹", found.toString()); assertTrue(found[1].startsWith("no label for TalkBack: node "), found.toString())
    }
}
