package com.chitieu.app.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** 1234567 -> "1.234.567" */
fun groupDigits(n: Long): String {
    val s = abs(n).toString()
    val sb = StringBuilder()
    s.forEachIndexed { i, c ->
        if (i > 0 && (s.length - i) % 3 == 0) sb.append('.')
        sb.append(c)
    }
    return (if (n < 0) "-" else "") + sb
}

fun money(n: Long): String = groupDigits(n) + " đ"

fun signedMoney(n: Long): String = (if (n > 0) "+" else "") + money(n)

private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
private val dateTimeFmt = SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault())

fun date(ms: Long): String = dateFmt.format(Date(ms))
fun dateTime(ms: Long): String = dateTimeFmt.format(Date(ms))

/** Hiển thị dấu chấm ngăn cách hàng nghìn khi nhập số tiền (chuỗi gốc chỉ chứa chữ số). */
object ThousandsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val out = StringBuilder()
        // origToTrans[i] = vị trí trong chuỗi đã format tương ứng với vị trí i trong chuỗi gốc
        val origToTrans = IntArray(raw.length + 1)
        raw.forEachIndexed { i, c ->
            if (i > 0 && (raw.length - i) % 3 == 0) out.append('.')
            origToTrans[i] = out.length
            out.append(c)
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
