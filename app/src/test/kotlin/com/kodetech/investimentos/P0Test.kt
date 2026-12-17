package com.kodetech.investimentos

import com.kodetech.investimentos.ui.theme.DarkTokens
import com.kodetech.investimentos.ui.theme.LightTokens
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class P0Test {
    @Test fun `INV-T-61-01 no color literals outside the generated theme and it matches the JSON`() {
        val literal = Regex("""Color\(0x|Color\.(Red|Green|Blue|Black|White|Gray|Yellow|Cyan|Magenta)|#[0-9A-Fa-f]{6}""")
        val offenders = File("src/main/kotlin").walk().filter { it.isFile && literal.containsMatchIn(it.readText()) }.toList()
        assertTrue(offenders.isEmpty(), "color literals in $offenders")

        val json = File("investimentos-tokens.json").readText()
        val surfaceLight = Regex(""""surface":\s*"#([0-9A-F]{6})"""").findAll(json).map { it.groupValues[1] }.toList()
        assertEquals(listOf("FFFFFF", "141828"), surfaceLight)
        assertEquals(0xFFFFFFFF.toInt(), LightTokens.surface.value.shr(32).toInt())
        assertEquals(0xFF141828.toInt(), DarkTokens.surface.value.shr(32).toInt())
    }

    @Test fun `INV-T-05-01 manifest disables platform backup and cleartext`() {
        val m = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android:allowBackup=\"false\"" in m)
        assertTrue("android:dataExtractionRules=\"@xml/data_extraction_rules\"" in m)
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        assertEquals(10, Regex("<exclude ").findAll(rules).count())
        assertTrue("cleartextTrafficPermitted=\"false\"" in File("src/main/res/xml/network_security_config.xml").readText())
        // shortcut: "plain SQLite cannot open the copied DB file" needs a device (SQLCipher is native); runs in androidTest at P2.
    }

    // INV-T-54-01 moved to P9PrivacyTest: it checks the merged manifest, after library permissions are removed

    @Test fun `INV-BR-64 every required test ID in the spec exists in a test`() {
        val id = Regex("""INV-T-[A-Z0-9]+-\d+""")
        val spec = id.findAll(File("../MeusInvestimentos_Android_Specification_v1.0.md").readText()).map { it.value }.toSet()
        val tests = listOf("../domain", "../data", "../app").flatMap { File(it, "src/test").walk().filter { f -> f.extension == "kt" } }
            .flatMap { f -> id.findAll(f.readText()).map { it.value } }.toSet()
        val notRequired = mapOf(
            "INV-T-P4-02" to "only the naming example in the spec's ID table",
            "INV-T-59-01" to "web-panel import blocked: needs a sample export (INV-R4)",
        )
        val missing = spec - tests - notRequired.keys
        assertTrue(missing.isEmpty(), "spec test IDs without a test: $missing")
        assertTrue(notRequired.keys.all { it in spec }, "stale exclusion: ${notRequired.keys - spec}")
    }
}
