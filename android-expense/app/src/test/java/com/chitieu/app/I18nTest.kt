package com.chitieu.app

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.data.CURRENCIES
import com.chitieu.app.data.currencyForLocale
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class I18nTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @After fun reset() = I18n.apply(ctx, "vi")

    /** Mọi chuỗi t("…") / tk("…") trong mã nguồn đều có bản dịch en và ru (game WIMM LIFE đang tạm dừng chưa bọc t()). */
    @Test fun everyKeyIsTranslated() {
        val src = File("src/main/java")
        assertTrue("run from the app module", src.isDirectory)
        val call = Regex("""(?<![\w.])tk?\("((?:[^"\\]|\\.)*)"""")
        val keys = src.walkTopDown()
            .filter { it.extension == "kt" && "/life/" !in it.path && it.name != "Life.kt" }
            .flatMap { f -> call.findAll(f.readText()).map { unescape(it.groupValues[1]) } }
            .toSet()
        assertTrue(keys.size > 300)
        for (lang in listOf("en", "ru")) {
            val cat = JSONObject(File("src/main/assets/i18n/$lang.json").readText())
            val missing = keys.filter { !cat.has(it) }
            assertTrue("$lang missing: $missing", missing.isEmpty())
            for (k in keys) {
                val v = cat.get(k)
                val forms = if (v is JSONObject) v.keys().asSequence().map { v.getString(it) }.toList() else listOf(v as String)
                for (f in forms) {
                    assertTrue("$lang empty: $k", f.isNotBlank())
                    assertEquals("$lang placeholders: $k", placeholders(k), placeholders(f))
                }
            }
        }
    }

    @Test fun translatesWithArgumentsAndPlurals() {
        I18n.apply(ctx, "en")
        assertEquals("Settings", t("Cài đặt"))
        assertEquals("Due 1/2 · 1 day left", t("Hạn {0} · còn {1} ngày", "1/2", 1))
        assertEquals("Due 1/2 · 3 days left", t("Hạn {0} · còn {1} ngày", "1/2", 3))
        assertEquals("Một chuỗi chưa dịch", t("Một chuỗi chưa dịch"))

        I18n.apply(ctx, "ru")
        assertEquals("Настройки", t("Cài đặt"))
        assertEquals("Просрочено на 1 день · срок x", t("Quá hạn {0} ngày · hạn {1}", 1, "x"))
        assertEquals("Просрочено на 3 дня · срок x", t("Quá hạn {0} ngày · hạn {1}", 3, "x"))
        assertEquals("Просрочено на 5 дней · срок x", t("Quá hạn {0} ngày · hạn {1}", 5, "x"))
        assertEquals("Просрочено на 21 день · срок x", t("Quá hạn {0} ngày · hạn {1}", 21, "x"))

        I18n.apply(ctx, "vi")
        assertEquals("Cài đặt", t("Cài đặt"))
        assertEquals("Hạn 1/2 · còn 3 ngày", t("Hạn {0} · còn {1} ngày", "1/2", 3))
    }

    @Test fun currencyNamesFollowLanguageAndDefaultByCountry() {
        val usd = CURRENCIES.first { it.code == "USD" }
        I18n.apply(ctx, "en")
        assertEquals("US Dollar", usd.name)
        I18n.apply(ctx, "ru")
        assertTrue(usd.name, usd.name.startsWith("Доллар"))
        assertEquals("RUB", currencyForLocale(Locale("ru", "RU")).code)
        assertEquals("INR", currencyForLocale(Locale("en", "IN")).code)
        assertEquals("BRL", currencyForLocale(Locale("pt", "BR")).code)
        assertEquals("VND", currencyForLocale(Locale("vi", "VN")).code)
        assertEquals("USD", currencyForLocale(Locale("xx", "AQ")).code)
    }

    private fun placeholders(s: String) = Regex("""\{\d}""").findAll(s).map { it.value }.toSortedSet()

    private fun unescape(s: String) = Regex("""\\(u[0-9a-fA-F]{4}|.)""").replace(s) { m ->
        val g = m.groupValues[1]
        if (g.length == 5) g.substring(1).toInt(16).toChar().toString()
        else when (g) { "n" -> "\n"; "t" -> "\t"; else -> g }
    }
}
