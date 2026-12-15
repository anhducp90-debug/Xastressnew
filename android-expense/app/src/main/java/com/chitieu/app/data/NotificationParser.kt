package com.chitieu.app.data

/**
 * Nhận diện giao dịch từ nội dung thông báo của app ngân hàng, ví điện tử hoặc SMS.
 * Hỗ trợ tiếng Việt, tiếng Anh và tiếng Nga (Sberbank: SMS từ 900 và app СберБанк Онлайн).
 * Chỉ dựa trên quy tắc, nên mặc định giao dịch sẽ chờ người dùng xác nhận.
 */
object NotificationParser {
    data class Result(val type: TxType, val amount: Long, val note: String)

    private val SKIP = listOf(
        // Tiếng Việt / Anh
        "otp", "mã xác thực", "ma xac thuc", "mã xác nhận", "ma xac nhan", "khuyến mãi", "khuyen mai",
        "ưu đãi", "uu dai", "voucher", "giảm giá", "giam gia", "mã giảm", "ma giam", "verification code",
        // Tiếng Nga: mã xác nhận, mật khẩu, quảng cáo, chào mời vay
        "код подтверждения", "никому не сообщайте", "не сообщайте", "пароль", "код:", "одобрен кредит",
        "одобрена кредит", "предварительно одобрен", "кредитный лимит", "акция", "скидк", "промокод",
    )
    private val INCOME = listOf(
        "nhận được", "nhan duoc", "vừa nhận", "vua nhan", "đã nhận", "da nhan", "nhận tiền", "nhan tien",
        "báo có", "bao co", "ghi có", "ghi co", "được cộng", "duoc cong", "cộng tiền", "cong tien",
        "hoàn tiền", "hoan tien", "received", "credited", "refund", "you got",
        "зачисление", "зачислен", "поступление", "поступил", "пополнение", "входящий перевод",
        "перевод от", "перевод из", "по сбп от", "вам перевел", "вам перевёл", "получен", "возврат",
        "отмена покупки", "отмена операции", "кэшбэк", "кешбэк", "зарплат", "аванс",
    )
    private val EXPENSE = listOf(
        "thanh toán", "thanh toan", "bị trừ", "bi tru", "trừ tiền", "tru tien", "đã chuyển", "da chuyen",
        "chuyển tiền thành công", "chuyen tien thanh cong", "chuyển đi", "chuyen di", "rút tiền", "rut tien",
        "báo nợ", "bao no", "ghi nợ", "ghi no", "debited", "paid", "payment", "spent", "purchase", "you sent",
        "покупка", "оплата", "списание", "списан", "выдача", "снятие", "перевод", "платёж", "платеж",
        "автоплатёж", "автоплатеж", "комиссия", "погашение",
    )
    private val BALANCE = listOf(
        "số dư", "so du", "sd:", "sd ", "sodu", "balance", "bal:", "avail", "баланс", "остаток", "доступно",
    )
    private val NOTE_KEYS = Regex(
        """(?iu)(?:\bND|nội dung|noi dung|lời nhắn|loi nhan|tin nhắn|description|memo|message|сообщение|комментарий|назначение)\s*[:：]\s*([^|\n]+)"""
    )

    private const val SP = "   " // khoảng trắng, kể cả khoảng trắng không ngắt (hay dùng trong số tiếng Nga)
    private val NUMBER = Regex(
        """(?U)(?<![\w.,:/])(\d{1,3}(?:[.,]\d{3})+|\d{1,3}(?:[$SP]\d{3})+|\d+)(?:[.,](\d{1,2}))?(?![\d.,]\d)"""
    )
    private val SUFFIX = Regex(
        """(?iu)^[$SP]?(vnd|vnđ|đ|usd|us\$|\$|eur|€|gbp|£|jpy|¥|krw|₩|thb|฿|sgd|aud|rub|рублей|рубля|рубль|руб\.?|р\.?|₽|d)(?!\p{L})"""
    )
    private val PREFIX = Regex("""(?iu)(\$|€|£|¥|₩|฿|₽|vnd|usd|eur|gbp|rub)[$SP]?$""")

    // Dùng để làm gọn ghi chú cho thông báo tiếng Nga
    private val CARD = Regex("""(?iU)\b(?:mir|visa|ecmc|maes|mc|счёт|счет|карта|карты)[\s\-*•]*\d{4}\b""")
    private val TIME = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\b""")
    private val DATE = Regex("""\b\d{1,2}\.\d{1,2}(?:\.\d{2,4})?\b""")
    private val CYRILLIC = Regex("""\p{IsCyrillic}""")

    private data class Candidate(
        val minor: Long, val sign: Char?, val currency: Boolean, val start: Int, val endWithSuffix: Int, val tokenStart: Int,
    )

    fun parse(title: String, text: String): Result? {
        val full = listOf(title, text).filter { it.isNotBlank() }.joinToString("\n")
        val lower = full.lowercase()
        if (SKIP.any { it in lower }) return null

        val candidates = NUMBER.findAll(lower).mapNotNull { m ->
            val intPart = m.groupValues[1].filter(Char::isDigit)
            if (intPart.length > 13) return@mapNotNull null
            val frac = m.groupValues[2].padEnd(2, '0').take(2)
            val minor = intPart.toLong() * 100 + frac.toLong()
            // Dấu +/- đứng ngay trước (không phải dấu gạch trong ngày tháng như 15-12-2026 hay MIR-1234)
            var i = m.range.first - 1
            var tokenStart = m.range.first
            while (i >= 0 && lower[i] in SP) i--
            var sign: Char? = null
            if (i >= 0 && (lower[i] == '+' || lower[i] == '-' || lower[i] == '−') &&
                (i == 0 || !lower[i - 1].isLetterOrDigit())
            ) {
                sign = if (lower[i] == '+') '+' else '-'
                tokenStart = i
            }
            val before = lower.substring(0, tokenStart)
            val after = lower.substring(m.range.last + 1)
            val suffix = SUFFIX.find(after)
            val prefix = PREFIX.find(before)
            if (prefix != null) tokenStart = prefix.range.first
            val currency = suffix != null || prefix != null
            val end = m.range.last + 1 + (suffix?.range?.last?.plus(1) ?: 0)
            if (minor == 0L) null else Candidate(minor, sign, currency, m.range.first, end, tokenStart)
        }.toList()

        val signed = candidates.firstOrNull { it.sign != null && (it.currency || it.minor >= 100_00) }
        val chosen = signed ?: candidates.firstOrNull { c ->
            c.currency && BALANCE.none { b -> lower.substring(maxOf(0, c.tokenStart - 14), c.tokenStart).contains(b) }
        } ?: return null

        val type = when (chosen.sign) {
            '+' -> TxType.INCOME
            '-' -> TxType.EXPENSE
            else -> {
                val inc = earliest(lower, INCOME)
                val exp = earliest(lower, EXPENSE)
                when {
                    inc == null && exp == null -> return null
                    exp == null -> TxType.INCOME
                    inc == null -> TxType.EXPENSE
                    // "Перевод" đơn thuần là chuyển đi; nếu có cụm chuyển đến (перевод от, по СБП от...) thì là thu
                    exp.third in WEAK_EXPENSE -> TxType.INCOME
                    // Cùng vị trí (VD "перевод от" và "перевод"): từ khoá dài hơn, cụ thể hơn thắng
                    inc.first == exp.first -> if (inc.second >= exp.second) TxType.INCOME else TxType.EXPENSE
                    inc.first < exp.first -> TxType.INCOME
                    else -> TxType.EXPENSE
                }
            }
        }

        val note = NOTE_KEYS.find(full)?.groupValues?.get(1)?.trim()?.trimEnd('.')?.takeIf { it.isNotBlank() }
            ?: (if (CYRILLIC.containsMatchIn(full)) russianNote(full, lower, chosen) else null)
            ?: title.ifBlank { text }.trim().take(80)
        return Result(type, chosen.minor, note)
    }

    private val WEAK_EXPENSE = setOf("перевод")

    /** Vị trí, độ dài và nội dung của từ khoá xuất hiện sớm nhất. */
    private fun earliest(lower: String, keys: List<String>): Triple<Int, Int, String>? =
        keys.mapNotNull { k -> lower.indexOf(k).takeIf { it >= 0 }?.let { Triple(it, k.length, k) } }
            .minWithOrNull(compareBy<Triple<Int, Int, String>> { it.first }.thenByDescending { it.second })

    /**
     * Thông báo kiểu Sberbank: "MIR-1234 15:20 Покупка 450р PYATEROCHKA Баланс: 12 345.67р"
     * -> "Покупка PYATEROCHKA". Bỏ số thẻ, giờ, ngày, số tiền và phần số dư.
     */
    private fun russianNote(full: String, lower: String, c: Candidate): String? {
        val balanceAt = BALANCE.mapNotNull { b -> lower.indexOf(b, c.endWithSuffix).takeIf { it >= 0 } }.minOrNull()
        val head = full.substring(0, c.tokenStart)
        val tail = full.substring(c.endWithSuffix, balanceAt ?: full.length)
        var s = "$head $tail"
        s = CARD.replace(s, " ")
        s = TIME.replace(s, " ")
        s = DATE.replace(s, " ")
        s = s.replace(Regex("""[\s|•,;:]+"""), " ").trim().trim('.', '-', '—', ' ')
        // Bỏ tiêu đề app lặp lại ở đầu (VD "СберБанк")
        s = s.replace(Regex("""(?iU)^(сбербанк|сбер|sberbank|900)\b\s*"""), "")
        return s.takeIf { it.length >= 3 }?.replaceFirstChar { it.uppercase() }?.take(80)
    }
}
