package com.chitieu.app.data

/**
 * Quan hệ giữa một khoản thu/chi và Sổ nợ.
 * - Cho người khác mượn = một khoản CHI → tạo khoản "Người khác nợ tôi".
 * - Đi vay / mượn tiền = một khoản THU → tạo khoản "Tôi nợ".
 * - Được trả nợ = THU, mình trả nợ = CHI → ghi một lần trả vào khoản nợ đang mở.
 */
sealed interface DebtAction {
    data object None : DebtAction
    data class NewDebt(val person: String, val dueAt: Long? = null) : DebtAction
    data class Repay(val debtId: Long) : DebtAction
}

/** Khoản thu/chi đã gắn với Sổ nợ: là khoản vay gốc ([paymentId] = null) hoặc một lần trả. */
data class DebtLink(val debt: Debt, val paymentId: Long?)

/** Đoán từ nội dung giao dịch (tiếng Việt, Anh, Nga) đây có phải khoản vay / cho mượn / trả nợ không. */
object DebtDetector {
    private val REPAY = listOf(
        "trả nợ", "tra no", "trả tiền mượn", "tra tien muon", "trả lại tiền", "tra lai tien", "hoàn trả", "hoan tra",
        "repay", "repaid", "pay back", "paid back", "payback", "paying back",
        "вернул", "вернула", "возврат долга", "отдал долг", "отдала долг", "погашение долга",
    )
    /** Chi: mình đưa tiền cho người khác mượn. */
    private val LEND = listOf(
        "cho vay", "cho mượn", "cho muon", "lend", "lent ", "loan to", "loaned to",
        "одолжил", "одолжила", "дал в долг", "дала в долг", "в долг", "займ", "заём", "заем",
    )
    private val LEND_PHRASE = Regex("""(?iu)(?<![\p{L}\p{N}_])cho\s+\S.{0,30}?\s(?:mượn|muon|vay)(?![\p{L}\p{N}_])""")

    /** Thu: mình vay / mượn tiền của người khác. */
    private val BORROW = listOf(
        "vay", "mượn", "muon", "borrow", "loan from", "loan",
        "занял", "заняла", "одолжил", "одолжила", "взял в долг", "взяла в долг", "в долг", "займ", "заём", "заем",
    )
    private val HONORIFICS = setOf(
        "anh", "chị", "chi", "em", "cô", "co", "chú", "chu", "bác", "bac", "ông", "ong", "bà", "ba", "bạn", "ban",
        "mr", "mrs", "ms", "miss", "dr",
    )

    private fun lower(s: String) = " " + s.lowercase() + " "

    fun directionFor(type: TxType, repay: Boolean): DebtDirection = when {
        // Trả nợ: THU = người khác trả mình (họ nợ mình); CHI = mình trả (mình nợ)
        repay -> if (type == TxType.INCOME) DebtDirection.OWED_TO_ME else DebtDirection.I_OWE
        // Khoản vay mới: CHI = cho mượn (họ nợ mình); THU = đi vay (mình nợ)
        else -> if (type == TxType.EXPENSE) DebtDirection.OWED_TO_ME else DebtDirection.I_OWE
    }

    /**
     * [strict] = true khi tự thêm không qua màn hình xác nhận (thông báo ngân hàng):
     * chỉ ghi trả nợ khi tên người khớp và số tiền không vượt số còn nợ.
     */
    fun detect(type: TxType, amount: Long, note: String, openDebts: List<Debt>, strict: Boolean): DebtAction {
        val n = lower(note)
        val candidates = openDebts.filter { !it.settled && it.direction == directionFor(type, repay = true) }
        val named = candidates.filter { mentions(n, it.person) }
        val hasRepay = REPAY.any { it in n }
        if (hasRepay) {
            named.singleOrNull()?.takeIf { !strict || amount <= it.remaining }?.let { return DebtAction.Repay(it.id) }
            if (!strict) candidates.singleOrNull()?.let { return DebtAction.Repay(it.id) }
        }
        val newKeys = if (type == TxType.EXPENSE) LEND else BORROW
        // "Cho Tuấn mượn", "cho anh Hùng vay": tên người nằm giữa
        val lendPhrase = type == TxType.EXPENSE && LEND_PHRASE.containsMatchIn(n)
        if (!hasRepay && (lendPhrase || newKeys.any { it in n })) {
            val person = extractPerson(note) ?: if (strict) note.trim().take(40) else ""
            if (!strict || person.isNotBlank()) return DebtAction.NewDebt(person)
        }
        // Chỉ khớp tên (VD "Перевод от Олега О." khi Олег đang nợ mình)
        named.singleOrNull()?.takeIf { amount <= it.remaining }?.let { return DebtAction.Repay(it.id) }
        return DebtAction.None
    }

    /** Nội dung có nhắc tới người này không (bỏ "anh/chị/Mr…", khớp đầu từ để chịu được đuôi biến cách tiếng Nga). */
    fun mentions(lowerNote: String, person: String): Boolean {
        val p = person.lowercase().trim()
        // Sau tên chỉ cho thêm đuôi biến cách tiếng Nga ("Олег" → "Олега", "Олегу"), không khớp "Minh" trong "Minhon"
        fun word(w: String) = Regex("(?<![\\p{L}\\d])" + Regex.escape(w) + "[а-яё]{0,2}(?![\\p{L}\\d])")
        if (p.length >= 2 && word(p).containsMatchIn(lowerNote)) return true
        val tokens = p.split(Regex("[\\s.,]+")).filter { it.length >= 3 && it !in HONORIFICS }
        return tokens.any { word(it).containsMatchIn(lowerNote) }
    }

    private val PERSON_PATTERNS = listOf(
        """cho\s+(.+?)\s+(?:mượn|muon|vay)""",
        """(?:vay|mượn|muon)\s+(?:tiền\s+|tien\s+)?(?:của\s+|cua\s+|từ\s+|tu\s+)?(.+)""",
        """(.+?)\s+(?:trả\s+nợ|tra\s+no|trả\s+lại|tra\s+lai)""",
        """(?:trả\s+nợ|tra\s+no|trả\s+lại|tra\s+lai)\s+(?:cho\s+)?(.+)""",
        """(?:lent|lend|loan(?:ed)?)\s+(?:money\s+)?to\s+(.+)""",
        """(?:borrowed|borrow|loan)\s+(?:money\s+)?from\s+(.+)""",
        """(.+?)\s+(?:repaid|paid\s+(?:me\s+)?back)""",
        """(?:repay|pay\s+back)\s+(.+)""",
        """(?:одолжил[аи]?|занял[аи]?|дал[аи]?\s+в\s+долг|взял[аи]?\s+в\s+долг)\s+(?:у\s+)?(.+)""",
        """(.+?)\s+вернул[аи]?""",
        """(?:\bот|\bдля|\bfrom|\bto|\btừ|\bcho)\s+(.+)""",
    ).map { Regex("(?iu)$it") }

    private val STOP = Regex("""(?iu)[.,;:·|()\[\]\n\p{Nd}+*#]|\s(?:mượn|muon|vay|tiền|tien|nợ|để|de|mua|money|for|on|at|долг|в\s+долг|на|за)(?![\p{L}\p{N}_])""")

    /** Tên người trong nội dung, VD "Cho Minh mượn" → "Minh", "Перевод от Олега О." → "Олега О". */
    fun extractPerson(note: String): String? {
        for (re in PERSON_PATTERNS) {
            val m = re.find(note) ?: continue
            var s = m.groupValues[1]
            STOP.find(s)?.let { s = s.substring(0, it.range.first) }
            s = s.trim().split(Regex("\\s+")).take(3).joinToString(" ").take(40).trim()
            if (s.length >= 2 && s.any { it.isLetter() }) return s.replaceFirstChar { it.titlecase() }
        }
        return null
    }
}
