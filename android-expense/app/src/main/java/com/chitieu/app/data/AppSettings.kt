package com.chitieu.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Đơn vị tiền tệ dùng để hiển thị. Số tiền luôn lưu theo đơn vị 1/100
 * (ví dụ 1 đ = 100, 1,50 $ = 150) nên đổi đơn vị không làm mất dữ liệu.
 */
data class CurrencyDef(
    val code: String,
    val symbol: String,
    val symbolBefore: Boolean,
    val group: Char,
    val decimalSep: Char,
    val decimals: Int,
) {
    /** Tên tiền tệ theo ngôn ngữ đang dùng (lấy từ dữ liệu CLDR của hệ thống). */
    val name: String
        get() = runCatching { java.util.Currency.getInstance(code).getDisplayName(com.chitieu.app.I18n.locale) }
            .getOrDefault(code).replaceFirstChar { it.titlecase(com.chitieu.app.I18n.locale) }
}

private const val NB = '\u00A0'

/** Thứ tự: VND, RUB (người dùng hiện có) rồi các đồng tiền phổ biến theo khu vực. */
val CURRENCIES = listOf(
    CurrencyDef("VND", "đ", false, '.', ',', 0),
    CurrencyDef("RUB", "₽", false, NB, ',', 2),
    CurrencyDef("USD", "$", true, ',', '.', 2),
    CurrencyDef("EUR", "€", false, '.', ',', 2),
    CurrencyDef("GBP", "£", true, ',', '.', 2),
    CurrencyDef("JPY", "¥", true, ',', '.', 0),
    CurrencyDef("KRW", "₩", true, ',', '.', 0),
    CurrencyDef("CNY", "CN¥", true, ',', '.', 2),
    CurrencyDef("HKD", "HK$", true, ',', '.', 2),
    CurrencyDef("TWD", "NT$", true, ',', '.', 0),
    CurrencyDef("THB", "฿", true, ',', '.', 2),
    CurrencyDef("SGD", "S$", true, ',', '.', 2),
    CurrencyDef("MYR", "RM", true, ',', '.', 2),
    CurrencyDef("IDR", "Rp", true, '.', ',', 0),
    CurrencyDef("PHP", "₱", true, ',', '.', 2),
    CurrencyDef("KHR", "៛", false, ',', '.', 0),
    CurrencyDef("LAK", "₭", false, ',', '.', 0),
    CurrencyDef("INR", "₹", true, ',', '.', 2),
    CurrencyDef("PKR", "Rs", true, ',', '.', 0),
    CurrencyDef("BDT", "৳", true, ',', '.', 2),
    CurrencyDef("AUD", "A$", true, ',', '.', 2),
    CurrencyDef("NZD", "NZ$", true, ',', '.', 2),
    CurrencyDef("CAD", "C$", true, ',', '.', 2),
    CurrencyDef("MXN", "MX$", true, ',', '.', 2),
    CurrencyDef("BRL", "R$", true, '.', ',', 2),
    CurrencyDef("ARS", "AR$", true, '.', ',', 2),
    CurrencyDef("CLP", "CLP$", true, '.', ',', 0),
    CurrencyDef("COP", "COL$", true, '.', ',', 0),
    CurrencyDef("PEN", "S/", true, ',', '.', 2),
    CurrencyDef("CHF", "CHF", true, '\'', '.', 2),
    CurrencyDef("PLN", "zł", false, NB, ',', 2),
    CurrencyDef("CZK", "Kč", false, NB, ',', 2),
    CurrencyDef("HUF", "Ft", false, NB, ',', 0),
    CurrencyDef("RON", "lei", false, '.', ',', 2),
    CurrencyDef("SEK", "kr", false, NB, ',', 2),
    CurrencyDef("NOK", "kr", false, NB, ',', 2),
    CurrencyDef("DKK", "kr.", false, '.', ',', 2),
    CurrencyDef("TRY", "₺", true, '.', ',', 2),
    CurrencyDef("UAH", "₴", false, NB, ',', 2),
    CurrencyDef("BYN", "Br", false, NB, ',', 2),
    CurrencyDef("KZT", "₸", false, NB, ',', 2),
    CurrencyDef("UZS", "сўм", false, NB, ',', 0),
    CurrencyDef("KGS", "сом", false, NB, ',', 2),
    CurrencyDef("GEL", "₾", false, NB, ',', 2),
    CurrencyDef("AMD", "֏", false, NB, ',', 0),
    CurrencyDef("AZN", "₼", false, NB, ',', 2),
    CurrencyDef("ILS", "₪", true, ',', '.', 2),
    CurrencyDef("AED", "AED", true, ',', '.', 2),
    CurrencyDef("SAR", "SAR", true, ',', '.', 2),
    CurrencyDef("EGP", "E£", true, ',', '.', 2),
    CurrencyDef("NGN", "₦", true, ',', '.', 2),
    CurrencyDef("KES", "KSh", true, ',', '.', 2),
    CurrencyDef("ZAR", "R", true, NB, '.', 2),
)

/** Tiền tệ theo quốc gia của điện thoại (cho lần mở app đầu tiên). */
fun currencyForLocale(locale: java.util.Locale): CurrencyDef {
    val code = runCatching { java.util.Currency.getInstance(locale).currencyCode }.getOrNull()
    return CURRENCIES.firstOrNull { it.code == code } ?: CURRENCIES.first { it.code == "USD" }
}

/** Cài đặt của app, lưu trong SharedPreferences, đọc được từ Compose (tự cập nhật giao diện). */
object AppSettings {
    private var prefs: SharedPreferences? = null

    var currency by mutableStateOf(CURRENCIES[0])
        private set
    /** "system" (theo điện thoại) hoặc mã ngôn ngữ vi / en / ru. */
    var language by mutableStateOf("system")
        private set
    var autoAdd by mutableStateOf(false)
        private set
    var monitoredApps by mutableStateOf<Set<String>>(emptySet())
        private set
    var pinEnabled by mutableStateOf(false)
        private set
    var pinLength by mutableStateOf(4)
        private set
    var autoReport by mutableStateOf(true)
        private set
    /** WIMM LIFE (lớp game). Mặc định tắt cho tới khi người dùng chủ động bật. */
    var lifeEnabled by mutableStateOf(false)
        private set
    var gameNotifications by mutableStateOf(true)
        private set

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs = p
        language = p.getString("language", "system") ?: "system"
        com.chitieu.app.I18n.apply(context, language)
        val saved = p.getString("currency", null)
        currency = when {
            saved != null -> CURRENCIES.firstOrNull { it.code == saved } ?: CURRENCIES[0]
            // Bản cũ mặc định VND mà không lưu: giữ VND cho người đang dùng, chỉ máy mới cài theo quốc gia
            p.all.isNotEmpty() -> CURRENCIES[0]
            else -> currencyForLocale(java.util.Locale.getDefault())
        }
        if (saved == null) p.edit().putString("currency", currency.code).apply()
        autoAdd = p.getBoolean("auto_add", false)
        monitoredApps = p.getStringSet("apps", emptySet())!!.toSet()
        pinEnabled = p.getString("pin_hash", null) != null
        pinLength = p.getInt("pin_len", 4)
        autoReport = p.getBoolean("auto_report", true)
        // WIMM LIFE tạm dừng ở bản phát hành (BuildConfig.LIFE = false): dữ liệu game giữ nguyên nhưng không hiển thị
        lifeEnabled = com.chitieu.app.BuildConfig.LIFE && p.getBoolean("life_enabled", false)
        gameNotifications = p.getBoolean("game_notifications", true)
    }

    fun updateCurrency(c: CurrencyDef) {
        currency = c
        prefs?.edit()?.putString("currency", c.code)?.apply()
    }

    /** Đổi ngôn ngữ; Activity cần recreate() để giao diện vẽ lại. */
    fun updateLanguage(context: Context, code: String) {
        language = code
        prefs?.edit()?.putString("language", code)?.apply()
        com.chitieu.app.I18n.apply(context.applicationContext, code)
    }

    fun updateAutoAdd(v: Boolean) {
        autoAdd = v
        prefs?.edit()?.putBoolean("auto_add", v)?.apply()
    }

    fun updateLifeEnabled(v: Boolean) {
        lifeEnabled = v && com.chitieu.app.BuildConfig.LIFE
        prefs?.edit()?.putBoolean("life_enabled", v)?.apply()
    }

    fun updateGameNotifications(v: Boolean) {
        gameNotifications = v
        prefs?.edit()?.putBoolean("game_notifications", v)?.apply()
    }

    fun updateAutoReport(v: Boolean) {
        autoReport = v
        prefs?.edit()?.putBoolean("auto_report", v)?.apply()
    }

    fun replaceMonitored(apps: Set<String>) {
        monitoredApps = apps
        prefs?.edit()?.putStringSet("apps", apps)?.apply()
    }

    var lastBackupAt: Long
        get() = prefs?.getLong("last_backup", 0) ?: 0
        set(v) { prefs?.edit()?.putLong("last_backup", v)?.apply() }

    fun setMonitored(pkg: String, on: Boolean) {
        monitoredApps = if (on) monitoredApps + pkg else monitoredApps - pkg
        prefs?.edit()?.putStringSet("apps", monitoredApps)?.apply()
    }

    // ---- Mã PIN: chỉ lưu hash có salt, không lưu PIN gốc ----

    fun setPin(pin: String?) {
        val e = prefs?.edit() ?: return
        if (pin == null) {
            e.remove("pin_hash").remove("pin_salt").remove("pin_len")
        } else {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
            e.putString("pin_salt", salt).putString("pin_hash", hash(salt, pin)).putInt("pin_len", pin.length)
            pinLength = pin.length
        }
        e.putInt("pin_failed", 0).putLong("pin_lockout", 0)
        e.apply()
        pinEnabled = pin != null
    }

    fun checkPin(pin: String): Boolean {
        val p = prefs ?: return false
        val salt = p.getString("pin_salt", null) ?: return false
        val stored = p.getString("pin_hash", null) ?: return false
        return MessageDigest.isEqual(stored.toByteArray(), hash(salt, pin).toByteArray())
    }

    /** Thời điểm (ms) được thử lại sau khi nhập sai nhiều lần. */
    var lockoutUntil: Long
        get() = prefs?.getLong("pin_lockout", 0) ?: 0
        set(v) { prefs?.edit()?.putLong("pin_lockout", v)?.apply() }

    var failedAttempts: Int
        get() = prefs?.getInt("pin_failed", 0) ?: 0
        set(v) { prefs?.edit()?.putInt("pin_failed", v)?.apply() }

    private fun hash(salt: String, pin: String): String {
        var d = (salt + pin).toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        repeat(10_000) { d = md.digest(d) }
        return d.toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}

/** Báo cho giao diện biết dữ liệu thay đổi từ bên ngoài (ví dụ thông báo ngân hàng mới). */
object DataEvents {
    val changes = MutableStateFlow(0)
    fun bump() = changes.update { it + 1 }
}
