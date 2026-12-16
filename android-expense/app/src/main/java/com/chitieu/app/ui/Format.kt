package com.chitieu.app.ui

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.chitieu.app.I18n
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.CurrencyDef
import java.util.Date
import kotlin.math.abs
import android.text.format.DateFormat as SysDateFormat

/**
 * Ngày giờ hiển thị theo cài đặt hệ thống của điện thoại:
 * múi giờ, định dạng ngày, kiểu 12h/24h. Tạo formatter mỗi lần gọi để
 * luôn theo đúng thay đổi (ví dụ đổi múi giờ khi đang mở app).
 */
@SuppressLint("StaticFieldLeak")
object Fmt {
    private var ctx: Context? = null
    fun init(context: Context) { ctx = context.applicationContext }
    fun is24h(): Boolean = ctx?.let { SysDateFormat.is24HourFormat(it) } ?: true
    // Định dạng theo ngôn ngữ của app (+ quốc gia của máy), kiểu 12h/24h theo cài đặt hệ thống
    fun date(ms: Long): String =
        java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, I18n.locale).format(Date(ms))
    fun time(ms: Long): String =
        SysDateFormat.format(SysDateFormat.getBestDateTimePattern(I18n.locale, if (is24h()) "Hm" else "hma"), ms).toString()
}

fun date(ms: Long): String = Fmt.date(ms)
fun time(ms: Long): String = Fmt.time(ms)
fun dateTime(ms: Long): String = "${Fmt.time(ms)} ${Fmt.date(ms)}"

/** Nhóm hàng nghìn: 1234567 -> "1.234.567" (dấu tùy tiền tệ). */
fun groupDigits(n: Long, sep: Char = '.'): String {
    val s = abs(n).toString()
    val sb = StringBuilder()
    s.forEachIndexed { i, c ->
        if (i > 0 && (s.length - i) % 3 == 0) sb.append(sep)
        sb.append(c)
    }
    return (if (n < 0) "-" else "") + sb
}

/** [minor] là số tiền theo đơn vị 1/100. */
fun money(minor: Long, c: CurrencyDef = AppSettings.currency): String {
    val a = abs(minor)
    // Số chẵn không hiện phần lẻ ("54 070 ₽" thay vì "54 070,00 ₽"), giống app ngân hàng
    val body = if (c.decimals == 0 || a % 100 == 0L) {
        groupDigits((a + 50) / 100, c.group)
    } else {
        groupDigits(a / 100, c.group) + c.decimalSep + (a % 100).toString().padStart(2, '0')
    }
    // Ký hiệu bằng chữ ("CHF", "Rp", "RM") cần dấu cách: "CHF 12.50"; ký hiệu như "$", "₹" thì viết liền
    val withSymbol = if (c.symbolBefore) c.symbol + (if (c.symbol.last().isLetter()) "\u00A0" else "") + body else "$body ${c.symbol}"
    return (if (minor < 0) "-" else "") + withSymbol
}

fun signedMoney(minor: Long): String = (if (minor > 0) "+" else "") + money(minor)

// ---- Nhập số tiền ----
// Chuỗi gốc trong ô nhập chỉ gồm chữ số và tối đa một dấu '.' làm dấu thập phân.

/** Lọc ký tự người dùng gõ thành chuỗi gốc hợp lệ. */
fun cleanAmountInput(v: String, c: CurrencyDef): String {
    val sb = StringBuilder()
    var seenDot = false
    var decimals = 0
    for (ch in v) {
        // Ô nhập chỉ nhận chuỗi gốc (không có dấu nhóm), nên '.' hoặc ',' đều là dấu thập phân.
        val isDecimal = c.decimals > 0 && (ch == '.' || ch == ',')
        when {
            ch.isDigit() && !seenDot -> sb.append(ch)
            ch.isDigit() && decimals < c.decimals -> { sb.append(ch); decimals++ }
            isDecimal && !seenDot -> { seenDot = true; sb.append('.') }
        }
    }
    var s = sb.toString()
    val intPart = s.substringBefore('.').trimStart('0').take(13)
    s = if (seenDot) intPart.ifEmpty { "0" } + "." + s.substringAfter('.') else intPart
    return s
}

fun amountToMinor(raw: String): Long? {
    if (raw.isEmpty()) return null
    val int = raw.substringBefore('.').ifEmpty { "0" }.toLongOrNull() ?: return null
    val frac = raw.substringAfter('.', "").padEnd(2, '0').take(2).toLong()
    return int * 100 + frac
}

fun minorToAmount(minor: Long, c: CurrencyDef): String {
    if (c.decimals == 0) return ((minor + 50) / 100).toString()
    val frac = minor % 100
    return (minor / 100).toString() + if (frac == 0L) "" else "." + frac.toString().padStart(2, '0')
}

/** Hiển thị ô nhập có dấu ngăn cách hàng nghìn và dấu thập phân theo tiền tệ. */
class AmountTransformation(private val c: CurrencyDef) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val intLen = raw.indexOf('.').let { if (it < 0) raw.length else it }
        val out = StringBuilder()
        val origToTrans = IntArray(raw.length + 1)
        raw.forEachIndexed { i, ch ->
            if (i in 1 until intLen && (intLen - i) % 3 == 0) out.append(c.group)
            origToTrans[i] = out.length
            out.append(if (ch == '.') c.decimalSep else ch)
        }
        origToTrans[raw.length] = out.length
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = origToTrans[offset.coerceIn(0, raw.length)]
            override fun transformedToOriginal(offset: Int): Int {
                for (i in raw.indices.reversed()) if (origToTrans[i] < offset) return i + 1
                return 0
            }
        }
        return TransformedText(AnnotatedString(out.toString()), mapping)
    }
}
