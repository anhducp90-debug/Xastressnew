package com.chitieu.app

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.icu.text.PluralRules
import org.json.JSONObject
import java.util.Locale

/**
 * Đa ngôn ngữ kiểu gettext: chuỗi tiếng Việt trong mã nguồn chính là khoá.
 * Bản dịch nằm ở assets/i18n/<mã ngôn ngữ>.json ({"Chuỗi gốc": "Bản dịch"}).
 * Thêm ngôn ngữ mới = thêm một file JSON và một dòng trong [LANGUAGES].
 *
 * Giữ chỗ: {0}, {1}… theo thứ tự tham số của [t].
 * Số nhiều: giá trị là object theo quy tắc CLDR, VD {"one": "{0} day", "other": "{0} days"};
 * dạng được chọn theo tham số số đầu tiên.
 */
object I18n {
    /** Ngôn ngữ gốc của mã nguồn. */
    const val SOURCE = "vi"
    /** Ngôn ngữ dự phòng khi điện thoại dùng ngôn ngữ app chưa hỗ trợ. */
    const val FALLBACK = "en"

    /** Mã ngôn ngữ → tên hiển thị bằng chính ngôn ngữ đó. */
    val LANGUAGES = linkedMapOf("vi" to "Tiếng Việt", "en" to "English", "ru" to "Русский")

    /** Ngôn ngữ đang dùng (vi / en / ru). */
    var lang: String = SOURCE
        private set
    var locale: Locale = Locale(SOURCE)
        private set

    private var catalog: JSONObject? = null
    private var plural: PluralRules? = null

    /** Ngôn ngữ của hệ thống nếu app hỗ trợ, ngược lại tiếng Anh. */
    fun systemLanguage(): String {
        val list = Resources.getSystem().configuration.locales
        for (i in 0 until list.size()) {
            val l = list[i].language
            if (l in LANGUAGES) return l
        }
        return FALLBACK
    }

    /** [pref] = "system" hoặc mã ngôn ngữ. Nạp bảng dịch tương ứng. */
    fun apply(context: Context, pref: String) {
        val code = if (pref in LANGUAGES) pref else systemLanguage()
        // Giữ quốc gia của hệ thống (định dạng ngày theo vùng), chỉ đổi ngôn ngữ
        val sys = Resources.getSystem().configuration.locales[0]
        locale = if (sys.language == code) sys else Locale(code, sys.country)
        lang = code
        catalog = if (code == SOURCE) null else load(context, code)
        plural = runCatching { PluralRules.forLocale(locale) }.getOrNull()
        Locale.setDefault(locale)
    }

    private fun load(context: Context, code: String): JSONObject? = runCatching {
        context.assets.open("i18n/$code.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
    }.getOrNull()

    /** Context có cấu hình theo ngôn ngữ của app (cho hộp thoại hệ thống, DatePicker…). */
    fun wrap(base: Context): Context {
        val conf = Configuration(base.resources.configuration)
        conf.setLocale(locale)
        return base.createConfigurationContext(conf)
    }

    internal fun translate(key: String, args: Array<out Any?>): String {
        val cat = catalog
        val raw: String = when (val v = cat?.opt(key)) {
            is String -> v.ifEmpty { key }
            is JSONObject -> {
                val n = args.firstOrNull { it is Number } as Number?
                val form = if (n != null) plural?.select(n.toDouble()) ?: "other" else "other"
                v.optString(form).ifEmpty { v.optString("other", key) }
            }
            else -> key
        }
        return if (args.isEmpty()) raw else format(raw, args)
    }

    private fun format(s: String, args: Array<out Any?>): String {
        val sb = StringBuilder(s.length + 16)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '{') {
                val end = s.indexOf('}', i)
                val idx = if (end > i) s.substring(i + 1, end).toIntOrNull() else null
                if (idx != null && idx in args.indices) {
                    sb.append(args[idx].toString()); i = end + 1; continue
                }
            }
            sb.append(c); i++
        }
        return sb.toString()
    }
}

/** Dịch chuỗi gốc tiếng Việt [vi] sang ngôn ngữ đang dùng, thay {0}, {1}… bằng [args]. */
fun t(vi: String, vararg args: Any?): String = I18n.translate(vi, args)

/** Đánh dấu chuỗi cần dịch nhưng chưa dịch ngay (giá trị khởi tạo một lần, dịch khi hiển thị bằng [t]). */
fun tk(vi: String): String = vi
