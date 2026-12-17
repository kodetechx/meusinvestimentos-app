package com.kodetech.investimentos.domain

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * :domain is a plain JVM module, so Android lint never checks it against minSdk 26, and the unit tests run on
 * Java 21 where these calls exist. On an Android 8 phone they are missing and the app crashes.
 * shortcut: a list of the calls we know of, not a full API check; switch to an API-signature check if :domain grows.
 */
class AndroidApiTest {
    private val missingOnApi26 = Regex("""Locale\.of\(|\b(List|Set|Map)\.of\(|\.datesUntil\(|\.sqrt\(|\.orElseThrow\(\)|Stream[^\n]*\.toList\(\)|HexFormat|\.transferTo\(|\.readAllBytes\(|Path\.of\(""")

    @Test fun `domain code calls no Java API missing on Android 8`() {
        val hits = File("src/main").walk().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().withIndex().filter { missingOnApi26.containsMatchIn(it.value) }.map { "${f.name}:${it.index + 1}: ${it.value.trim()}" }
        }.toList()
        assertTrue(File("src/main").isDirectory, "run from the :domain module directory")
        assertTrue(hits.isEmpty(), hits.joinToString("\n"))
    }

    @Test fun `the check catches a known call`() = assertTrue(missingOnApi26.containsMatchIn("""val l = Locale.of("pt", "BR")"""))
}
