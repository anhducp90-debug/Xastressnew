package com.chitieu.app.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android dùng bộ regex ICU, khác JVM chạy test: cờ U (UNICODE_CHARACTER_CLASS) trong "(?U)" / "(?iU)"
 * hợp lệ trên JVM nhưng làm app crash trên điện thoại ("invalid flag"). Test này chặn tái phát.
 */
class RegexPortabilityTest {
    private val inlineU = Regex("""\(\?[a-zA-Z]*U[a-zA-Z]*[):]""")

    @Test fun sourcesUseNoUnicodeCharacterClassFlag() {
        val bad = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                val code = line.substringBefore("//")
                if (inlineU.containsMatchIn(code) || "UNICODE_CHARACTER_CLASS" in code) "${f.name}:${i + 1}" else null
            }
        }.toList()
        assertTrue("Cờ regex U không chạy trên Android: $bad", bad.isEmpty())
    }

    /** Mọi Regex đang dùng trong các bộ nhận diện; xuất ra file nếu có -DregexDump để kiểm tra bằng ICU. */
    @Test fun runtimePatternsHaveNoUFlag() {
        val patterns = listOf(NotificationParser, DebtDetector, BankLexicon).flatMap { obj ->
            obj.javaClass.declaredFields.flatMap { f ->
                f.isAccessible = true
                when (val v = f.get(obj)) {
                    is Regex -> listOf(v.pattern)
                    is List<*> -> v.filterIsInstance<Regex>().map { it.pattern }
                    else -> emptyList()
                }
            }
        }
        assertTrue(patterns.size >= 8)
        patterns.forEach { assertTrue(it, !inlineU.containsMatchIn(it)) }
        System.getProperty("regexDump")?.let { File(it).writeText(patterns.joinToString("\n")) }
    }
}
