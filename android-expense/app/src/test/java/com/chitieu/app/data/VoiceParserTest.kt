package com.chitieu.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceParserTest {
    private fun check(text: String, type: TxType?, amount: Long?, currency: String?, note: String, daysAgo: Int = 0) {
        val r = VoiceParser.parse(text)
        assertEquals("type: $text", type, r.type)
        assertEquals("amount: $text", amount, r.amount)
        assertEquals("currency: $text", currency, r.currency)
        assertEquals("note: $text", note, r.note)
        assertEquals("days: $text", daysAgo, r.daysAgo)
    }

    @Test fun userExamples() {
        check("Thu 5000 rub từ quỹ cá nhân", TxType.INCOME, 5000_00, "RUB", "Quỹ cá nhân")
        check("Chi 3000 rub cho việc mua quần áo", TxType.EXPENSE, 3000_00, "RUB", "Mua quần áo")
        check("Chi 3.000 rúp cho việc mua quần áo", TxType.EXPENSE, 3000_00, "RUB", "Mua quần áo")
    }

    @Test fun vietnameseNumberWords() {
        check("Chi năm trăm nghìn tiền điện", TxType.EXPENSE, 500_000_00, null, "Điện")
        check("thu hai triệu rưỡi lương tháng mười hai", TxType.INCOME, 2_500_000_00, null, "Lương tháng mười hai")
        check("chi 50k ăn trưa hôm qua", TxType.EXPENSE, 50_000_00, null, "Ăn trưa", daysAgo = 1)
        check("chi ba mươi lăm nghìn đổ xăng", TxType.EXPENSE, 35_000_00, null, "Đổ xăng")
        check("thu 1,5 triệu đồng bán đồ cũ", TxType.INCOME, 1_500_000_00, "VND", "Bán đồ cũ")
    }

    @Test fun debtsKeepTheirMeaning() {
        check("Chi 3000 rub cho Minh mượn", TxType.EXPENSE, 3000_00, "RUB", "Cho Minh mượn")
        check("Thu 2000 rub Minh trả nợ", TxType.INCOME, 2000_00, "RUB", "Minh trả nợ")
        check("vay chị Lan 10 triệu", TxType.INCOME, 10_000_000_00, null, "Vay chị Lan")
    }

    @Test fun englishAndRussian() {
        check("Spent 12.50 dollars on lunch yesterday", TxType.EXPENSE, 12_50, "USD", "Lunch", daysAgo = 1)
        check("income five thousand two hundred from freelance", TxType.INCOME, 5200_00, null, "Freelance")
        check("Расход пять тысяч рублей на одежду", TxType.EXPENSE, 5000_00, "RUB", "Одежду")
        check("Доход 45 000 рублей зарплата", TxType.INCOME, 45_000_00, "RUB", "Зарплата")
        check("Потратил полторы тысячи на такси вчера", TxType.EXPENSE, 1500_00, null, "Такси", daysAgo = 1)
    }

    @Test fun missingAmount() {
        val r = VoiceParser.parse("chi tiền mua sách")
        assertEquals(TxType.EXPENSE, r.type)
        assertNull(r.amount)
    }
}
