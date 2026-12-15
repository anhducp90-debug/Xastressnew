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
    val name: String,
    val symbol: String,
    val symbolBefore: Boolean,
    val group: Char,
    val decimalSep: Char,
    val decimals: Int,
)

val CURRENCIES = listOf(
    CurrencyDef("VND", "Việt Nam đồng", "đ", false, '.', ',', 0),
    CurrencyDef("RUB", "Rúp Nga", "₽", false, '\u00A0', ',', 2),
    CurrencyDef("USD", "Đô la Mỹ", "$", true, ',', '.', 2),
    CurrencyDef("EUR", "Euro", "€", false, '.', ',', 2),
    CurrencyDef("GBP", "Bảng Anh", "£", true, ',', '.', 2),
    CurrencyDef("JPY", "Yên Nhật", "¥", true, ',', '.', 0),
    CurrencyDef("KRW", "Won Hàn Quốc", "₩", true, ',', '.', 0),
    CurrencyDef("CNY", "Nhân dân tệ", "CN¥", true, ',', '.', 2),
    CurrencyDef("THB", "Baht Thái", "฿", true, ',', '.', 2),
    CurrencyDef("SGD", "Đô la Singapore", "S$", true, ',', '.', 2),
    CurrencyDef("AUD", "Đô la Úc", "A$", true, ',', '.', 2),
)

/** Cài đặt của app, lưu trong SharedPreferences, đọc được từ Compose (tự cập nhật giao diện). */
object AppSettings {
    private var prefs: SharedPreferences? = null

    var currency by mutableStateOf(CURRENCIES[0])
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
        currency = CURRENCIES.firstOrNull { it.code == p.getString("currency", "VND") } ?: CURRENCIES[0]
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
