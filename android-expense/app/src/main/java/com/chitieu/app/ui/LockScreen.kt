package com.chitieu.app.ui

import com.chitieu.app.t
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import kotlinx.coroutines.delay

const val PIN_MIN = 4
const val PIN_MAX = 6

/**
 * Bàn phím nhập PIN.
 * [autoLength]: tự gửi khi đủ số ký tự (khi mở khoá); null = cần bấm nút ✓ (khi đặt PIN mới).
 * [resetKey] đổi giá trị để xoá các số đã nhập.
 */
@Composable
fun PinPad(
    title: String,
    subtitle: String?,
    error: String?,
    autoLength: Int?,
    enabled: Boolean = true,
    resetKey: Any = Unit,
    onSubmit: (String) -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    var pin by remember(resetKey) { mutableStateOf("") }
    Surface(Modifier.fillMaxSize(), color = Wimm.colors.ivory) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            WimmLogo(60.dp)
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(autoLength ?: maxOf(PIN_MIN, pin.length)) { i ->
                    val filled = i < pin.length
                    Box(
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            }
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                error?.let { Text(it, color = ExpenseColor, textAlign = TextAlign.Center) }
            }
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")
            keys.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { k ->
                        val submitKey = k == "✓"
                        if (submitKey && autoLength != null) {
                            Spacer(Modifier.size(76.dp))
                            return@forEach
                        }
                        val keyEnabled = enabled && when (k) {
                            "⌫" -> pin.isNotEmpty()
                            "✓" -> pin.length >= PIN_MIN
                            else -> pin.length < (autoLength ?: PIN_MAX)
                        }
                        TextButton(
                            onClick = {
                                when (k) {
                                    "⌫" -> pin = pin.dropLast(1)
                                    "✓" -> onSubmit(pin)
                                    else -> {
                                        pin += k
                                        if (autoLength != null && pin.length == autoLength) onSubmit(pin)
                                    }
                                }
                            },
                            enabled = keyEnabled,
                            modifier = Modifier.size(76.dp),
                            shape = CircleShape,
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                containerColor = if (k == "⌫" || k == "✓") androidx.compose.ui.graphics.Color.Transparent else Wimm.colors.card,
                                contentColor = Wimm.colors.ink,
                                disabledContainerColor = if (k == "⌫" || k == "✓") androidx.compose.ui.graphics.Color.Transparent else Wimm.colors.card,
                            ),
                        ) {
                            when (k) {
                                "⌫" -> Icon(Icons.AutoMirrored.Filled.Backspace, t("Xoá"))
                                "✓" -> Icon(Icons.Default.Check, t("Xác nhận"))
                                else -> Text(k, fontSize = 28.sp, fontWeight = FontWeight.Medium, fontFamily = Inter)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            onCancel?.let {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = it) { Text(t("Hủy")) }
            }
        }
    }
}

/**
 * Kiểm tra mã PIN hiện tại. Nhập sai 5 lần sẽ phải chờ 30 giây.
 */
@Composable
fun VerifyPin(title: String, subtitle: String?, onSuccess: () -> Unit, onCancel: (() -> Unit)? = null) {
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lockedUntil = AppSettings.lockoutUntil
    val waiting = lockedUntil > now
    LaunchedEffect(lockedUntil, attempt) {
        while (AppSettings.lockoutUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }
    PinPad(
        title = title,
        subtitle = subtitle,
        error = if (waiting) t("Nhập sai quá nhiều lần. Thử lại sau {0} giây", (lockedUntil - now + 999) / 1000) else error,
        autoLength = AppSettings.pinLength,
        enabled = !waiting,
        resetKey = attempt,
        onSubmit = { pin ->
            if (AppSettings.checkPin(pin)) {
                AppSettings.failedAttempts = 0
                onSuccess()
            } else {
                val failed = AppSettings.failedAttempts + 1
                AppSettings.failedAttempts = failed
                if (failed % 5 == 0) AppSettings.lockoutUntil = System.currentTimeMillis() + 30_000
                now = System.currentTimeMillis()
                error = t("Mã PIN không đúng")
                attempt++
            }
        },
        onCancel = onCancel,
    )
}

/** Đặt mã PIN mới: nhập 2 lần để xác nhận. */
@Composable
fun SetupPin(onDone: (String) -> Unit, onCancel: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(0) }
    PinPad(
        title = if (first == null) t("Đặt mã PIN mới") else t("Nhập lại mã PIN"),
        subtitle = if (first == null) t("Từ {0} đến {1} chữ số, rồi bấm ✓", PIN_MIN, PIN_MAX) else t("Để xác nhận"),
        error = error,
        autoLength = first?.length,
        resetKey = step,
        onSubmit = { pin ->
            val f = first
            when {
                f == null -> { first = pin; error = null }
                f == pin -> onDone(pin)
                else -> { first = null; error = t("Hai lần nhập không khớp, hãy đặt lại") }
            }
            step++
        },
        onCancel = onCancel,
    )
}

/** Trạng thái khoá của app (tồn tại suốt vòng đời process). */
object AppLock {
    private const val GRACE_MS = 30_000L
    var locked by mutableStateOf(false)
        private set
    private var backgroundAt = 0L

    fun lockIfEnabled() { locked = AppSettings.pinEnabled }
    fun unlock() { locked = false }

    /** Gọi khi app vào nền (onStop). */
    fun onBackground() { backgroundAt = android.os.SystemClock.elapsedRealtime() }

    /** Gọi khi app hiện lại (onStart): khoá nếu đã ở nền quá 30 giây (cho phép mở camera/thư viện ảnh). */
    fun onForeground() {
        if (AppSettings.pinEnabled && backgroundAt != 0L &&
            android.os.SystemClock.elapsedRealtime() - backgroundAt > GRACE_MS
        ) locked = true
        backgroundAt = 0L
    }
}
