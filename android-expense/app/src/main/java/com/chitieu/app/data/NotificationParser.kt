package com.chitieu.app.data

/**
 * Nhận diện giao dịch từ thông báo / tin nhắn của ngân hàng và ví điện tử ở nhiều quốc gia.
 * Không phụ thuộc ngân hàng cụ thể: dựa trên số tiền đi kèm ký hiệu/mã tiền tệ, dấu +/−
 * và từ khoá thu/chi/số dư của nhiều ngôn ngữ (xem [BankLexicon]).
 * Chỉ dựa trên quy tắc, nên mặc định giao dịch chờ người dùng xác nhận.
 */
object NotificationParser {
    /** [currency] = mã ISO 4217 nếu nhận ra chắc chắn (VD "RUB", "USD"), null nếu không rõ. */
    data class Result(val type: TxType, val amount: Long, val note: String, val currency: String? = null)

    private const val SP = "    '’" // dấu nhóm hàng nghìn kiểu khoảng trắng / dấu nháy

    private val NUMBER = Regex(
        // 1,23,456 (Ấn Độ) | 1.234 / 1,234 / 1 234 / 1'234 | 1234 ; phần lẻ 1–2 chữ số
        // Không dùng cờ U (UNICODE_CHARACTER_CLASS): Android (ICU) báo lỗi "invalid flag" và app crash → dùng \p{Nd}
        """(?<!\p{Nd})(\p{Nd}{1,2}(?:,\p{Nd}{2})+,\p{Nd}{3}|\p{Nd}{1,3}(?:[.,]\p{Nd}{3})+|\p{Nd}{1,3}(?:[$SP]\p{Nd}{3})+|\p{Nd}+)(?:[.,](\p{Nd}{1,2}))?(?![\p{Nd}.,]\p{Nd})"""
    )

    private data class Candidate(
        val minor: Long, val sign: Char?, val currency: String?, val hasCurrency: Boolean,
        val start: Int, val tokenStart: Int, val tokenEnd: Int,
    )

    private val CARD = Regex(
        """(?iu)(?:(?<![\p{L}\p{N}_])(?:mir|visa|ecmc|maes|mc|amex|card|thẻ|tk|acct|a/c|account|счёт|счет|карта|карты|cuenta|tarjeta|carte|compte|karte|konto|conta|cartão|kartu|rekening|kart|karty)(?!\p{L})|カード|卡|카드)[\s\u00A0\-*•·xX#№.:]*\p{Nd}{2,}"""
    )
    private val MASKED = Regex("""[*xX•·#]{1,}\p{Nd}{3,6}(?![\p{L}\p{N}_])""")
    private val LONG_DIGITS = Regex("""\d{6,}""")
    private val TIME = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\b""")
    private val DATE = Regex("""\b\d{1,4}[./-]\d{1,2}(?:[./-]\d{2,4})?\b""")

    fun parse(title: String, text: String): Result? {
        val full = normalize(listOf(title, text).filter { it.isNotBlank() }.joinToString("\n"))
        // Chuyển chữ thường từng ký tự để giữ nguyên vị trí (VD chữ İ tiếng Thổ khi viết thường dài 2 ký tự)
        val lower = String(CharArray(full.length) { full[it].lowercaseChar() })
        if (BankLexicon.SKIP.any { it in lower }) return null
        val textStart = if (title.isNotBlank() && text.isNotBlank()) title.length + 1 else 0

        val candidates = NUMBER.findAll(lower).mapNotNull { m ->
            val (intRaw, fracRaw) = m.groupValues[1] to m.groupValues[2]
            val intPart = intRaw.filter(Char::isDigit)
            if (intPart.isEmpty() || intPart.length > 13) return@mapNotNull null
            val minor = intPart.toLong() * 100 + fracRaw.padEnd(2, '0').take(2).toLong()
            if (minor == 0L) return@mapNotNull null

            val st = m.range.first
            if (m.range.last + 1 < lower.length && lower[m.range.last + 1].isDigit()) return@mapNotNull null

            // Ký hiệu/mã tiền tệ đứng ngay trước hoặc ngay sau số
            val pre = currencyBefore(full, lower, st)
            // Số dính liền chữ cái (không phải chữ Hán/Hàn/Thái) hoặc dấu . , : / chỉ hợp lệ khi đó là ký hiệu tiền: "Rp150.000", "Rs.1,234"
            val prev = if (st > 0) lower[st - 1] else ' '
            if ((prev in ".,:/" || (prev.isLetter() && !isCjk(prev))) && pre == null) return@mapNotNull null
            val post = currencyAfter(full, lower, m.range.last + 1)
            var tokenStart = pre?.first ?: m.range.first
            val tokenEnd = post?.first ?: (m.range.last + 1)

            // Dấu +/− đứng trước (số hoặc ký hiệu tiền), không phải dấu gạch trong ngày tháng / số thẻ
            var i = tokenStart - 1
            while (i >= 0 && lower[i] in SP) i--
            var sign: Char? = null
            if (i >= 0 && lower[i] in "+-−–" && (i == 0 || !lower[i - 1].isLetterOrDigit())) {
                sign = if (lower[i] == '+') '+' else '-'
                tokenStart = i
            }
            val code = pre?.second ?: post?.second
            Candidate(minor, sign, code?.takeIf { it.isNotEmpty() }, pre != null || post != null, m.range.first, tokenStart, tokenEnd)
        }.toList()

        val signed = candidates.firstOrNull { it.sign != null && (it.hasCurrency || it.minor >= 100_00) }
        val chosen = signed ?: candidates.firstOrNull { c ->
            c.hasCurrency && BankLexicon.BALANCE.none { b -> lower.substring(maxOf(0, c.tokenStart - 18), c.tokenStart).contains(b) }
        } ?: return null

        val type = when (chosen.sign) {
            '+' -> TxType.INCOME
            '-' -> TxType.EXPENSE
            // Ưu tiên nội dung; tiêu đề (tên ứng dụng như "支付宝") chỉ dùng khi nội dung không có từ khoá
            else -> (if (textStart > 0) keywordType(lower.substring(textStart)) else null) ?: keywordType(lower) ?: return null
        }

        val note = noteKey(full)
            ?: cleanNote(full, lower, chosen, textStart)
            ?: title.ifBlank { text }.trim().take(80)
        return Result(type, chosen.minor, note, chosen.currency)
    }

    /** Chữ số / dấu câu toàn khổ (tiếng Nhật, Trung) -> ASCII. */
    private fun normalize(s: String): String = buildString(s.length) {
        for (ch in s) append(
            when (ch) {
                in '０'..'９' -> '0' + (ch - '０')
                '，' -> ','
                '．' -> '.'
                '－' -> '-'
                '＋' -> '+'
                else -> ch
            }
        )
    }

    /** (vị trí bắt đầu, mã ISO hoặc "" nếu không rõ) của ký hiệu tiền ngay trước [pos]. */
    private fun currencyBefore(full: String, lower: String, pos: Int): Pair<Int, String>? {
        var end = pos
        while (end > 0 && lower[end - 1] in SP) end--
        // Mã ISO viết hoa: "USD 12.50", "RUB 450"
        if (end >= 3) {
            val code = full.substring(end - 3, end)
            if (code in BankLexicon.ISO_CODES && (end - 3 == 0 || !full[end - 4].isLetter())) return (end - 3) to code
        }
        for ((sym, code) in BankLexicon.PREFIX_SYMBOLS) {
            val s = end - sym.length
            if (s < 0 || !lower.regionMatches(s, sym, 0, sym.length)) continue
            if (sym.first().isLetter() && s > 0 && lower[s - 1].isLetter()) continue
            return s to code
        }
        return null
    }

    /** (vị trí kết thúc, mã ISO hoặc "") của ký hiệu tiền ngay sau [pos]. */
    private fun currencyAfter(full: String, lower: String, pos: Int): Pair<Int, String>? {
        var start = pos
        while (start < lower.length && lower[start] in SP) start++
        if (start + 3 <= full.length) {
            val code = full.substring(start, start + 3)
            if (code in BankLexicon.ISO_CODES && (start + 3 == full.length || !full[start + 3].isLetter())) return (start + 3) to code
        }
        for ((sym, code) in BankLexicon.SUFFIX_SYMBOLS) {
            if (!lower.regionMatches(start, sym, 0, sym.length)) continue
            val e = start + sym.length
            // Ký hiệu chữ cái không được dính vào một từ khác (VD "р" trong "раза")
            if (sym.last().isLetter() && e < lower.length && lower[e].isLetter() && !isCjk(lower[e])) continue
            return e to code
        }
        return null
    }

    private fun isCjk(c: Char) = Character.UnicodeScript.of(c.code).let {
        it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA ||
            it == Character.UnicodeScript.KATAKANA || it == Character.UnicodeScript.HANGUL || it == Character.UnicodeScript.THAI
    }

    /** Thu hay chi theo từ khoá xuất hiện sớm nhất (từ khoá dài, cụ thể hơn thắng khi cùng vị trí). */
    private fun keywordType(lower: String): TxType? {
        val inc = earliest(lower, BankLexicon.INCOME)
        val exp = earliest(lower, BankLexicon.EXPENSE)
        return when {
            inc == null && exp == null -> null
            exp == null -> TxType.INCOME
            inc == null -> if (exp.third in BankLexicon.WEAK_TRANSFER && BankLexicon.FROM_HINTS.any { it in lower }) TxType.INCOME else TxType.EXPENSE
            exp.third in BankLexicon.WEAK_TRANSFER -> TxType.INCOME
            inc.first == exp.first -> if (inc.second >= exp.second) TxType.INCOME else TxType.EXPENSE
            inc.first < exp.first -> TxType.INCOME
            else -> TxType.EXPENSE
        }
    }

    private fun earliest(lower: String, keys: List<String>): Triple<Int, Int, String>? =
        keys.mapNotNull { k -> lower.indexOf(k).takeIf { it >= 0 }?.let { Triple(it, k.length, k) } }
            .minWithOrNull(compareBy<Triple<Int, Int, String>> { it.first }.thenByDescending { it.second })

    private fun noteKey(full: String): String? =
        BankLexicon.NOTE_KEYS.find(full)?.groupValues?.get(1)?.trim()?.trimEnd('.', '。')?.takeIf { it.isNotBlank() }

    /**
     * Ghi chú gọn từ chính thông báo: bỏ số thẻ/tài khoản, giờ, ngày, số tiền và phần số dư.
     * VD "MIR-1234 15:20 Покупка 450р PYATEROCHKA Баланс: 12 345.67р" -> "Покупка PYATEROCHKA".
     */
    private fun cleanNote(full: String, lower: String, c: Candidate, textStart: Int): String? {
        val from = minOf(textStart, c.tokenStart)
        val balanceAt = BankLexicon.BALANCE.mapNotNull { b -> lower.indexOf(b, c.tokenEnd).takeIf { it >= 0 } }.minOrNull()
        val head = full.substring(from, c.tokenStart)
        val tail = full.substring(c.tokenEnd, balanceAt ?: full.length)
        var s = "$head $tail"
        val sl = String(CharArray(s.length) { s[it].lowercaseChar() })
        if (BankLexicon.BALANCE.any { it in sl }) return null // phần còn lại chủ yếu là thông tin số dư
        s = CARD.replace(s, " ")
        s = MASKED.replace(s, " ")
        s = LONG_DIGITS.replace(s, " ")
        s = TIME.replace(s, " ")
        s = DATE.replace(s, " ")
        s = s.replace(Regex("""[\s|•·,;:]+"""), " ").trim().trim('.', '-', '—', ' ', '。')
        s = s.replace(Regex("""(?iu)^(сбербанк|сбер|sberbank|900)(?![\p{L}\p{N}_])\s*"""), "")
        return s.takeIf { it.length >= 3 }?.replaceFirstChar { it.uppercase() }?.take(80)
    }
}
