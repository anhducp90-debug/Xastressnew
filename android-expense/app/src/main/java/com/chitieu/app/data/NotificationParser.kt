package com.chitieu.app.data

/**
 * Nhận diện giao dịch từ nội dung thông báo của app ngân hàng, ví điện tử hoặc SMS.
 * Chỉ dựa trên quy tắc đơn giản, nên giao dịch nhận được sẽ chờ người dùng xác nhận.
 */
object NotificationParser {
    data class Result(val type: TxType, val amount: Long, val note: String)

    private val SKIP = listOf(
        "otp", "mã xác thực", "ma xac thuc", "mã xác nhận", "ma xac nhan", "khuyến mãi", "khuyen mai",
        "ưu đãi", "uu dai", "voucher", "giảm giá", "giam gia", "mã giảm", "ma giam", "verification code",
    )
    private val INCOME = listOf(
        "nhận được", "nhan duoc", "vừa nhận", "vua nhan", "đã nhận", "da nhan", "nhận tiền", "nhan tien",
        "báo có", "bao co", "ghi có", "ghi co", "được cộng", "duoc cong", "cộng tiền", "cong tien",
        "hoàn tiền", "hoan tien", "received", "credited", "refund", "you got",
    )
    private val EXPENSE = listOf(
        "thanh toán", "thanh toan", "bị trừ", "bi tru", "trừ tiền", "tru tien", "đã chuyển", "da chuyen",
        "chuyển tiền thành công", "chuyen tien thanh cong", "chuyển đi", "chuyen di", "rút tiền", "rut tien",
        "báo nợ", "bao no", "ghi nợ", "ghi no", "debited", "paid", "payment", "spent", "purchase", "you sent",
    )
    private val BALANCE = listOf("số dư", "so du", "sd:", "sd ", "sodu", "balance", "bal:", "avail")
    private val NOTE_KEYS = Regex(
        """(?i)(?:\bND|nội dung|noi dung|lời nhắn|loi nhan|tin nhắn|description|memo|message)\s*[:：]\s*([^|\n]+)"""
    )
    private val NUMBER = Regex("""(?<![\w.,])(\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,](\d{1,2}))?(?![\d.,]\d)""")
    private val SUFFIX = Regex("""^\s?(vnd|vnđ|đ|d|usd|us\$|\$|eur|€|gbp|£|jpy|¥|krw|₩|thb|฿|sgd|aud)(?![a-zà-ỹ])""")
    private val PREFIX = Regex("""(\$|€|£|¥|₩|฿|vnd|usd|eur|gbp)\s?$""")

    private data class Candidate(val minor: Long, val sign: Char?, val currency: Boolean, val start: Int)

    fun parse(title: String, text: String): Result? {
        val full = listOf(title, text).filter { it.isNotBlank() }.joinToString("\n")
        val lower = full.lowercase()
        if (SKIP.any { it in lower }) return null

        val candidates = NUMBER.findAll(lower).mapNotNull { m ->
            val intPart = m.groupValues[1].replace(".", "").replace(",", "")
            if (intPart.length > 13) return@mapNotNull null
            val frac = m.groupValues[2].padEnd(2, '0').take(2).ifEmpty { "00" }
            val minor = intPart.toLong() * 100 + frac.toLong()
            // Dấu +/- đứng ngay trước (không phải dấu gạch trong ngày tháng như 15-12-2026)
            var i = m.range.first - 1
            var prefixEnd = i + 1
            while (i >= 0 && lower[i] == ' ') i--
            var sign: Char? = null
            if (i >= 0 && (lower[i] == '+' || lower[i] == '-') && (i == 0 || !lower[i - 1].isLetterOrDigit())) {
                sign = lower[i]
                prefixEnd = i
            }
            val before = lower.substring(0, prefixEnd)
            val after = lower.substring(m.range.last + 1)
            val currency = SUFFIX.containsMatchIn(after) || PREFIX.containsMatchIn(before)
            if (minor == 0L) null else Candidate(minor, sign, currency, m.range.first)
        }.toList()

        val signed = candidates.firstOrNull { it.sign != null && (it.currency || it.minor >= 100_00) }
        val chosen = signed ?: candidates.firstOrNull { c ->
            c.currency && BALANCE.none { b -> lower.substring(maxOf(0, c.start - 14), c.start).contains(b) }
        } ?: return null

        val type = when (chosen.sign) {
            '+' -> TxType.INCOME
            '-' -> TxType.EXPENSE
            else -> {
                val inc = INCOME.mapNotNull { k -> lower.indexOf(k).takeIf { it >= 0 } }.minOrNull()
                val exp = EXPENSE.mapNotNull { k -> lower.indexOf(k).takeIf { it >= 0 } }.minOrNull()
                when {
                    inc == null && exp == null -> return null
                    exp == null -> TxType.INCOME
                    inc == null -> TxType.EXPENSE
                    inc < exp -> TxType.INCOME
                    else -> TxType.EXPENSE
                }
            }
        }

        val note = NOTE_KEYS.find(full)?.groupValues?.get(1)?.trim()?.trimEnd('.')
            ?.takeIf { it.isNotBlank() }
            ?: title.ifBlank { text }.trim().take(80)
        return Result(type, chosen.minor, note)
    }
}
