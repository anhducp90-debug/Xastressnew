package com.chitieu.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationParserTest {
    private fun check(title: String, text: String, type: TxType, amountMinor: Long, note: String? = null) {
        val r = NotificationParser.parse(title, text)
            ?: throw AssertionError("Không nhận diện được: $text")
        assertEquals(type, r.type)
        assertEquals(amountMinor, r.amount)
        note?.let { assertEquals(it, r.note) }
    }

    @Test fun vcbIncome() = check(
        "Thông báo VCB",
        "Số dư TK VCB 0011001234567 +500,000 VND lúc 15-12-2026 10:20:11. Số dư 12,345,678 VND. Ref MBVCB.123.ABC chuyen tien",
        TxType.INCOME, 500_000_00,
    )

    @Test fun techcombankExpense() = check(
        "Techcombank",
        "Tài khoản: 19031234567890\nSố tiền: -150,000 VND\nSố dư: 2,000,000 VND\nNội dung: Thanh toan QR",
        TxType.EXPENSE, 150_000_00, "Thanh toan QR",
    )

    @Test fun mbExpense() = check(
        "",
        "TK 0123xxx|GD: -1,200,000VND 15/12/26 10:20 |SD: 5,000,000VND|ND: Chuyen tien nha",
        TxType.EXPENSE, 1_200_000_00, "Chuyen tien nha",
    )

    @Test fun momoIncomeByKeyword() = check(
        "Nhận tiền thành công",
        "Bạn vừa nhận 200.000đ từ NGUYEN VAN A. Lời nhắn: tra tien an",
        TxType.INCOME, 200_000_00, "tra tien an",
    )

    @Test fun walletPaymentByKeyword() = check(
        "Thanh toán thành công",
        "Bạn đã thanh toán 85.000đ cho Highlands Coffee. Số dư ví: 1.000.000đ",
        TxType.EXPENSE, 85_000_00,
    )

    @Test fun usdWithCents() = check("PayPal", "You received $12.50 from John", TxType.INCOME, 12_50)

    @Test fun ignoresPromotion() = assertNull(NotificationParser.parse("Shopee", "Ưu đãi giảm 50.000đ cho đơn hàng đầu tiên"))

    @Test fun ignoresOtp() = assertNull(NotificationParser.parse("VCB", "Mã OTP của bạn là 123456, số tiền 2.000.000 VND"))

    @Test fun ignoresBalanceOnly() = assertNull(NotificationParser.parse("Bank", "Số dư tài khoản của bạn là 1.000.000đ"))

    @Test fun ignoresChat() = assertNull(NotificationParser.parse("Minh", "Tối nay 7 giờ đi ăn nhé, bàn số 12"))

    // ---------- Sberbank (SMS 900 và app СберБанк Онлайн) ----------

    @Test fun sberSmsPurchase() = check(
        "900", "MIR-1234 15:20 Покупка 450р PYATEROCHKA Баланс: 12 345.67р",
        TxType.EXPENSE, 450_00, "Покупка PYATEROCHKA",
    )

    @Test fun sberSmsSalary() = check(
        "900", "СЧЁТ1234 10:05 зачисление зарплаты 85 000р Баланс: 100 000р",
        TxType.INCOME, 85_000_00, "Зачисление зарплаты",
    )

    @Test fun sberSmsTransferOut() = check(
        "900", "MIR-1234 12:00 Перевод 1 500р Баланс: 20 000р",
        TxType.EXPENSE, 1_500_00, "Перевод",
    )

    @Test fun sberSmsTransferIn() = check(
        "900", "MIR-1234 12:00 Перевод из Т-Банк +5 000р от Иван И. Баланс: 25 000р",
        TxType.INCOME, 5_000_00, "Перевод из Т-Банк от Иван И",
    )

    @Test fun sberSmsCashWithDate() = check(
        "900", "MIR-1234 15.12.26 09:30 Выдача 5 000р ATM 123456 Баланс: 3 000р",
        TxType.EXPENSE, 5_000_00, "Выдача ATM 123456",
    )

    @Test fun sberPushPurchaseWithKopecks() = check(
        "СберБанк", "Покупка 1\u00A0250,50 ₽ в магазине Магнит. Баланс 8\u00A0400,00 ₽",
        TxType.EXPENSE, 1_250_50, "Покупка в магазине Магнит",
    )

    @Test fun sberPushIncomingWithMessage() = check(
        "Перевод от Ивана И.", "+3 000 ₽ · Сообщение: за обед",
        TxType.INCOME, 3_000_00, "за обед",
    )

    @Test fun sberSbpIncoming() = check(
        "СберБанк", "Перевод по СБП от Ивана И. 2 000 ₽. Баланс 10 000 ₽",
        TxType.INCOME, 2_000_00,
    )

    @Test fun sberRefund() = check(
        "900", "MIR-1234 18:40 Отмена покупки 799р OZON Баланс: 5 799р",
        TxType.INCOME, 799_00,
    )

    @Test fun sberIgnoresCode() = assertNull(
        NotificationParser.parse("900", "Код: 54321. Никому не сообщайте код. Покупка 999р")
    )

    @Test fun sberIgnoresLoanOffer() = assertNull(
        NotificationParser.parse("СберБанк", "Вам предварительно одобрен кредит до 300 000р")
    )

    @Test fun sberIgnoresBalanceOnly() = assertNull(
        NotificationParser.parse("900", "MIR-1234 Баланс: 12 345.67р")
    )
}
