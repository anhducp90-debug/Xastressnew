package com.chitieu.app.data

import kotlin.math.roundToLong

/**
 * Hiểu câu nói (đã chuyển thành văn bản) để tạo khoản thu/chi.
 * VD: "Thu 5000 rub từ quỹ cá nhân", "Chi 3 nghìn rúp cho việc mua quần áo",
 * "Chi năm trăm nghìn cho Minh mượn", "Spent 12.50 dollars on lunch yesterday", "Расход пять тысяч рублей на одежду".
 *
 * Không dùng cờ regex U (Android/ICU không hỗ trợ) — xem RegexPortabilityTest.
 */
object VoiceParser {
    data class Result(
        val type: TxType?,
        /** Số tiền theo đơn vị 1/100; null nếu không nghe rõ. */
        val amount: Long?,
        /** Mã tiền tệ nghe được (VD "RUB"), null nếu không nói. */
        val currency: String?,
        val note: String,
        /** 0 = hôm nay, 1 = hôm qua… */
        val daysAgo: Int,
        val transcript: String,
    )

    private val INCOME_WORDS = listOf(
        "thu", "nhận", "nhan", "được", "duoc", "lương", "luong", "thưởng", "thuong",
        "income", "received", "receive", "got", "earned", "salary",
        "доход", "получил", "получила", "получено", "приход", "зарплата", "поступление",
    )
    private val EXPENSE_WORDS = listOf(
        "chi", "mua", "trả", "tra", "tiêu", "tieu", "đóng", "dong", "nộp", "nop",
        "expense", "spent", "spend", "paid", "pay", "bought", "buy",
        "расход", "потратил", "потратила", "купил", "купила", "заплатил", "заплатила", "оплата", "оплатил",
    )

    private val CURRENCY_WORDS: List<Pair<String, String>> = listOf(
        "rub" to "RUB", "rúp" to "RUB", "rup" to "RUB", "rouble" to "RUB", "roubles" to "RUB", "ruble" to "RUB", "rubles" to "RUB",
        "рубль" to "RUB", "рубля" to "RUB", "рублей" to "RUB", "руб" to "RUB", "₽" to "RUB",
        "đồng" to "VND", "dong" to "VND", "vnd" to "VND", "vnđ" to "VND", "đ" to "VND",
        "đô" to "USD", "usd" to "USD", "dollar" to "USD", "dollars" to "USD", "bucks" to "USD", "доллар" to "USD", "доллара" to "USD", "долларов" to "USD", "$" to "USD",
        "euro" to "EUR", "euros" to "EUR", "eur" to "EUR", "евро" to "EUR", "€" to "EUR",
        "tệ" to "CNY", "yuan" to "CNY", "юань" to "CNY", "юаней" to "CNY",
        "yên" to "JPY", "yen" to "JPY", "иен" to "JPY", "won" to "KRW", "baht" to "THB", "bạt" to "THB",
        "bảng" to "GBP", "pound" to "GBP", "pounds" to "GBP", "фунт" to "GBP", "фунтов" to "GBP",
        "tenge" to "KZT", "тенге" to "KZT", "гривна" to "UAH", "гривен" to "UAH", "hryvnia" to "UAH",
        "rupee" to "INR", "rupees" to "INR", "рупий" to "INR",
    )

    // ---- Số đọc bằng chữ (Việt, Anh, Nga) ----
    private val UNITS: Map<String, Double> = mapOf(
        "không" to 0.0, "linh" to 0.0, "lẻ" to 0.0, "một" to 1.0, "mốt" to 1.0, "hai" to 2.0, "ba" to 3.0, "bốn" to 4.0, "tư" to 4.0,
        "năm" to 5.0, "lăm" to 5.0, "nhăm" to 5.0, "sáu" to 6.0, "bảy" to 7.0, "bẩy" to 7.0, "tám" to 8.0, "chín" to 9.0, "mười" to 10.0,
        "zero" to 0.0, "one" to 1.0, "a" to 1.0, "an" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0,
        "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0, "twelve" to 12.0, "thirteen" to 13.0,
        "fourteen" to 14.0, "fifteen" to 15.0, "sixteen" to 16.0, "seventeen" to 17.0, "eighteen" to 18.0, "nineteen" to 19.0,
        "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "fifty" to 50.0, "sixty" to 60.0, "seventy" to 70.0, "eighty" to 80.0, "ninety" to 90.0,
        "ноль" to 0.0, "один" to 1.0, "одна" to 1.0, "одну" to 1.0, "два" to 2.0, "две" to 2.0, "три" to 3.0, "четыре" to 4.0, "пять" to 5.0,
        "шесть" to 6.0, "семь" to 7.0, "восемь" to 8.0, "девять" to 9.0, "десять" to 10.0, "одиннадцать" to 11.0, "двенадцать" to 12.0,
        "тринадцать" to 13.0, "четырнадцать" to 14.0, "пятнадцать" to 15.0, "шестнадцать" to 16.0, "семнадцать" to 17.0,
        "восемнадцать" to 18.0, "девятнадцать" to 19.0, "двадцать" to 20.0, "тридцать" to 30.0, "сорок" to 40.0, "пятьдесят" to 50.0,
        "шестьдесят" to 60.0, "семьдесят" to 70.0, "восемьдесят" to 80.0, "девяносто" to 90.0,
        "сто" to 100.0, "двести" to 200.0, "триста" to 300.0, "четыреста" to 400.0, "пятьсот" to 500.0, "шестьсот" to 600.0,
        "семьсот" to 700.0, "восемьсот" to 800.0, "девятьсот" to 900.0, "полторы" to 1.5, "полтора" to 1.5,
    )
    /** Hệ số nhân ngay trong nhóm dưới nghìn. */
    private val SMALL_MULT: Map<String, Double> = mapOf("mươi" to 10.0, "trăm" to 100.0, "hundred" to 100.0)
    /** Bậc lớn (kết thúc một nhóm). */
    private val SCALES: Map<String, Double> = mapOf(
        "nghìn" to 1e3, "ngàn" to 1e3, "nghin" to 1e3, "ngan" to 1e3, "k" to 1e3, "thousand" to 1e3, "grand" to 1e3,
        "тысяча" to 1e3, "тысячи" to 1e3, "тысяч" to 1e3, "тыс" to 1e3, "тысячу" to 1e3,
        "triệu" to 1e6, "trieu" to 1e6, "tr" to 1e6, "củ" to 1e6, "million" to 1e6, "millions" to 1e6,
        "миллион" to 1e6, "миллиона" to 1e6, "миллионов" to 1e6, "млн" to 1e6,
        "tỷ" to 1e9, "tỉ" to 1e9, "billion" to 1e9, "миллиард" to 1e9, "миллиарда" to 1e9, "миллиардов" to 1e9, "млрд" to 1e9,
    )

    private val DAYS: List<Pair<String, Int>> = listOf(
        "hôm kia" to 2, "позавчера" to 2, "day before yesterday" to 2,
        "hôm qua" to 1, "hom qua" to 1, "yesterday" to 1, "вчера" to 1,
        "hôm nay" to 0, "today" to 0, "сегодня" to 0,
    )

    /** Từ nối đứng đầu phần nội dung, bỏ đi: "từ quỹ…" → "quỹ…", "cho việc mua…" → "mua…". */
    private val LEAD = listOf(
        "cho việc", "cho viec", "vào việc", "để", "de", "từ", "tu", "cho", "vào", "vao", "về", "ve", "tiền", "tien", "là", "la",
        "for the", "for", "from", "on", "to", "of", "at",
        "на", "за", "от", "для", "в", "с",
    )

    private val GLUED = Regex("""^(\p{Nd}+(?:\.\p{Nd}+)?)(k|tr|củ|m)$""")

    /** Động từ chỉ mang nghĩa thu/chi — bỏ khỏi nội dung. ("mua", "buy" giữ lại vì là nội dung.) */
    private val TYPE_ONLY = setOf(
        "thu", "chi", "income", "expense", "spent", "spend", "paid", "pay", "received", "receive", "got", "earned",
        "доход", "расход", "приход", "потратил", "потратила", "заплатил", "заплатила", "получил", "получила", "получено",
    )

    private fun tokens(s: String) = s.split(Regex("""[\s,;:!?]+""")).filter { it.isNotBlank() }

    /** Gộp số viết tách nhóm: "5 000" / "5.000" / "5,000" → "5000"; giữ phần lẻ "12.50" / "5,5". */
    private fun joinDigitGroups(s: String): String {
        var out = s.replace('\u00A0', ' ')
        val group = Regex("""(\p{Nd})[ .,](\p{Nd}{3})(?!\p{Nd})""")
        while (true) {
            val next = group.replace(out) { it.groupValues[1] + it.groupValues[2] }
            if (next == out) break
            out = next
        }
        // dấu phẩy thập phân → chấm
        return Regex("""(\p{Nd}),(\p{Nd}{1,2})(?!\p{Nd})""").replace(out) { it.groupValues[1] + "." + it.groupValues[2] }
    }

    private fun numberOf(tok: String): Double? = tok.trim('.').toDoubleOrNull()

    /** Tìm số tiền đầu tiên: trả về (giá trị, chỉ số token đầu, chỉ số token cuối + 1). */
    private fun findAmount(tks: List<String>): Triple<Double, Int, Int>? {
        var i = 0
        while (i < tks.size) {
            val t = tks[i]
            val starts = numberOf(t) != null || GLUED.matches(t) || (t in UNITS && t !in setOf("a", "an", "năm", "ba", "tư")) || t in SMALL_MULT ||
                // "năm", "ba", "a" chỉ tính là số khi theo sau là từ số
                ((t in setOf("năm", "ba", "tư", "a", "an")) && i + 1 < tks.size && (tks[i + 1] in SCALES || tks[i + 1] in SMALL_MULT || tks[i + 1] in UNITS))
            if (!starts) { i++; continue }
            var total = 0.0
            var current = 0.0
            var j = i
            var any = false
            while (j < tks.size) {
                val w = tks[j]
                val num = numberOf(w)
                // "5k", "5tr"
                val glued = GLUED.find(w)
                when {
                    glued != null -> {
                        val v = glued.groupValues[1].toDouble()
                        total += (current + v) * (if (glued.groupValues[2] == "k") 1e3 else 1e6); current = 0.0; any = true
                    }
                    num != null -> { current += num; any = true }
                    w in UNITS -> { current += UNITS.getValue(w); any = true }
                    w == "mươi" -> { current = (if (current == 0.0) 1.0 else current) * 10; any = true }
                    w in SMALL_MULT -> { current = (if (current == 0.0) 1.0 else current) * SMALL_MULT.getValue(w); any = true }
                    w in SCALES -> { total += (if (current == 0.0) 1.0 else current) * SCALES.getValue(w); current = 0.0; any = true }
                    w == "rưỡi" || w == "rưởi" -> {
                        // "hai triệu rưỡi" = 2,5 triệu; "trăm rưỡi" = 150
                        val prev = tks.getOrNull(j - 1)
                        val sc = SCALES[prev] ?: SMALL_MULT[prev] ?: 0.0
                        total += sc / 2; any = true
                    }
                    w == "and" || w == "và" || w == "linh" || w == "lẻ" -> if (j + 1 < tks.size && (numberOf(tks[j + 1]) != null || tks[j + 1] in UNITS)) Unit else break
                    else -> break
                }
                j++
            }
            if (any && total + current > 0) return Triple(total + current, i, j)
            i = j + 1
        }
        return null
    }

    fun parse(transcript: String): Result {
        val raw = transcript.trim()
        var s = joinDigitGroups(raw)
        // ký hiệu dính số: "$12.50", "500₽"
        s = s.replace(Regex("""([$€₽])(\p{Nd})"""), "$1 $2").replace(Regex("""(\p{Nd})([$€₽])"""), "$1 $2")

        var daysAgo = 0
        for ((w, d) in DAYS) if (Regex("(?iu)(?<![\\p{L}])" + Regex.escape(w) + "(?![\\p{L}])").containsMatchIn(s)) {
            daysAgo = d; s = Regex("(?iu)" + Regex.escape(w)).replace(s, " "); break
        }

        val orig = tokens(s)
        val tks = orig.map { it.lowercase() }

        // Loại: ưu tiên từ đầu câu
        var type: TxType? = null
        var typeIdx = -1
        for ((i, t) in tks.withIndex().take(3)) {
            if (t in INCOME_WORDS && !(t == "được" && i > 0)) { type = TxType.INCOME; typeIdx = i; break }
            if (t in EXPENSE_WORDS) { type = TxType.EXPENSE; typeIdx = i; break }
        }
        // Từ đầu tiên là "thu"/"chi"/"доход"… thì bỏ khỏi nội dung; "mua", "trả", "nhận"… thì giữ (là một phần nội dung)
        val dropTypeWord = typeIdx >= 0 && tks[typeIdx] in TYPE_ONLY

        val amt = findAmount(tks)
        var currency: String? = null
        val drop = HashSet<Int>()
        if (dropTypeWord) drop += typeIdx
        if (amt != null) {
            for (k in amt.second until amt.third) drop += k
            // tiền tệ ngay sau (hoặc trước) số tiền
            listOf(amt.third, amt.third + 1, amt.second - 1).forEach { k ->
                val w = tks.getOrNull(k)?.trim('.') ?: return@forEach
                if (currency == null) CURRENCY_WORDS.firstOrNull { it.first == w }?.let { currency = it.second; drop += k }
            }
            // "đô la", "việt nam đồng"
            if (currency == "USD" && tks.getOrNull(amt.third + 1) == "la") drop += amt.third + 1
        }
        if (currency == null) for ((k, w) in tks.withIndex()) {
            CURRENCY_WORDS.firstOrNull { it.first == w.trim('.') && it.first.length >= 3 }?.let { currency = it.second; drop += k }
            if (currency != null) break
        }

        var note = orig.filterIndexed { k, _ -> k !in drop }.joinToString(" ").trim().trim('.', ',', '-')
        // "Cho Minh mượn" giữ nguyên chữ "cho" (để nhận diện sổ nợ)
        val lendPhrase = Regex("""(?iu)^cho\s+\S.*?\s(mượn|muon|vay)(?![\p{L}\p{N}_])""").containsMatchIn(note)
        if (!lendPhrase) {
            var changed = true
            while (changed) {
                changed = false
                for (lead in LEAD) if (note.equals(lead, true) || note.startsWith("$lead ", true)) { note = note.substring(lead.length).trim(); changed = true; break }
            }
        }
        note = note.replaceFirstChar { it.titlecase() }

        // Không có từ Thu/Chi: đoán theo khoản vay/cho mượn, rồi theo từ khoá ngân hàng
        if (type == null) {
            val l = " ${raw.lowercase()} "
            type = when {
                Regex("""(?<![\p{L}])cho\s+\S.*?\s(mượn|vay)""").containsMatchIn(l) || "lent" in l || "одолжил" in l && " у " !in l -> TxType.EXPENSE
                Regex("""(?<![\p{L}])(vay|mượn|borrowed|занял)""").containsMatchIn(l) -> TxType.INCOME
                else -> null // hộp xác nhận cho người dùng chọn
            }
        }

        val minor = amt?.first?.let { (it * 100).roundToLong() }?.takeIf { it > 0 }
        return Result(type, minor, currency, note, daysAgo, raw)
    }
}
