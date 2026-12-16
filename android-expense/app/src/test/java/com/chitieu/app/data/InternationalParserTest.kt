package com.chitieu.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Thông báo mẫu của ngân hàng/ví nhiều quốc gia (đã ẩn số tài khoản). */
class InternationalParserTest {
    private fun check(title: String, text: String, type: TxType, minor: Long, currency: String? = null, note: String? = null) {
        val r = NotificationParser.parse(title, text) ?: throw AssertionError("Không nhận diện được: $text")
        assertEquals(text, type, r.type)
        assertEquals(text, minor, r.amount)
        if (currency != null) assertEquals(text, currency, r.currency)
        if (note != null) assertEquals(text, note, r.note)
    }

    // Mỹ / Anh / Ấn Độ / Singapore
    @Test fun usChase() = check("Chase", "You made a \$45.20 transaction with STARBUCKS on Dec 15 with card ending 1234.", TxType.EXPENSE, 45_20)
    @Test fun usZelleIn() = check("Bank of America", "You received \$250.00 from JOHN SMITH via Zelle.", TxType.INCOME, 250_00)
    @Test fun ukMonzo() = check("Monzo", "£12.99 at Tesco. Balance £1,234.56", TxType.EXPENSE, 12_99, "GBP")
    @Test fun ukSalary() = check("Barclays", "Salary of £2,450.00 has been credited to your account ending 4321", TxType.INCOME, 2_450_00, "GBP")
    @Test fun indiaUpi() = check("HDFC Bank", "Rs.1,23,456.00 debited from A/c XX1234 on 15-12-26 to VPA shop@upi. Avl bal Rs.50,000.00", TxType.EXPENSE, 1_23_456_00, "INR")
    @Test fun indiaCredit() = check("SBI", "INR 5,000.00 credited to your A/c XX9876 by UPI ref 1234567890", TxType.INCOME, 5_000_00, "INR")
    @Test fun singapore() = check("DBS", "S\$35.80 spent on your card ending 1111 at GRAB.", TxType.EXPENSE, 35_80, "SGD")

    // Châu Âu
    @Test fun germany() = check("Sparkasse", "Kartenzahlung 23,45 € bei REWE. Kontostand: 1.234,56 €", TxType.EXPENSE, 23_45, "EUR")
    @Test fun germanyIn() = check("N26", "Gutschrift: 1.500,00 € von Arbeitgeber GmbH", TxType.INCOME, 1_500_00, "EUR")
    @Test fun france() = check("BNP Paribas", "Paiement par carte de 18,90 EUR chez CARREFOUR. Solde : 980,10 EUR", TxType.EXPENSE, 18_90, "EUR")
    @Test fun spain() = check("BBVA", "Compra con tarjeta por 32,50 € en MERCADONA", TxType.EXPENSE, 32_50, "EUR")
    @Test fun italy() = check("Intesa", "Bonifico ricevuto di 300,00 EUR da Mario Rossi", TxType.INCOME, 300_00, "EUR")
    @Test fun poland() = check("mBank", "Płatność kartą 45,99 zł w ŻABKA. Saldo: 1 234,00 zł", TxType.EXPENSE, 45_99, "PLN")
    @Test fun turkey() = check("Garanti BBVA", "Kartınızdan 250,00 TL harcama yapılmıştır. Bakiye: 1.000,00 TL", TxType.EXPENSE, 250_00, "TRY")
    @Test fun swiss() = check("UBS", "Payment of CHF 1'250.50 to SBB", TxType.EXPENSE, 1_250_50, "CHF")
    @Test fun ukraine() = check("monobank", "Оплата 350 ₴ АТБ. Баланс 12 000 ₴", TxType.EXPENSE, 350_00, "UAH")
    @Test fun kazakhstan() = check("Kaspi", "Покупка 4 500 ₸ Magnum. Доступно 120 000 ₸", TxType.EXPENSE, 4_500_00, "KZT")

    // Mỹ Latinh
    @Test fun brazilPix() = check("Nubank", "Pix recebido: R\$ 1.234,56 de MARIA SILVA", TxType.INCOME, 1_234_56, "BRL")
    @Test fun brazilBuy() = check("Itaú", "Compra aprovada no cartão final 1234: R\$ 89,90 em IFOOD", TxType.EXPENSE, 89_90, "BRL")
    @Test fun mexico() = check("BBVA México", "Se realizó un cargo por \$1,250.00 MXN en OXXO", TxType.EXPENSE, 1_250_00)

    // Châu Á
    @Test fun indonesia() = check("BCA", "Transaksi pembayaran Rp150.000 di TOKOPEDIA berhasil", TxType.EXPENSE, 150_000_00, "IDR")
    @Test fun indonesiaIn() = check("Mandiri", "Dana masuk Rp 2.500.000 dari BUDI", TxType.INCOME, 2_500_000_00, "IDR")
    @Test fun thailand() = check("KBank", "เงินเข้า 1,500.00 บาท จากนายสมชาย", TxType.INCOME, 1_500_00, "THB")
    @Test fun china() = check("招商银行", "您尾号1234的账户消费人民币128.50元，余额5000.00元", TxType.EXPENSE, 128_50, "CNY")
    @Test fun chinaIn() = check("支付宝", "收到转账 200.00元", TxType.INCOME, 200_00, "CNY")
    @Test fun japan() = check("三井住友カード", "ご利用金額：３，２８０円 ご利用先：セブンイレブン", TxType.EXPENSE, 3_280_00, "JPY")
    @Test fun korea() = check("KB국민카드", "50,000원 승인 GS25 잔액 1,200,000원", TxType.EXPENSE, 50_000_00, "KRW")
    @Test fun philippines() = check("GCash", "You have received ₱500.00 from JUAN DELA CRUZ", TxType.INCOME, 500_00, "PHP")
    @Test fun malaysia() = check("Maybank", "RM45.00 has been debited from your account for payment to GRAB", TxType.EXPENSE, 45_00, "MYR")

    // Không phải giao dịch
    @Test fun otpEnglish() = assertNull(NotificationParser.parse("Chase", "Your verification code is 123456. Do not share it."))
    @Test fun otpChinese() = assertNull(NotificationParser.parse("招商银行", "您的验证码是123456，请勿泄露"))
    @Test fun otpKorean() = assertNull(NotificationParser.parse("KB", "인증번호 [482910]"))
    @Test fun balanceOnlyEnglish() = assertNull(NotificationParser.parse("Bank", "Your available balance is \$1,234.56"))
    @Test fun turkishCapitalI() = check("İş Bankası", "İŞLEM: 120,00 TL ödeme yapıldı", TxType.EXPENSE, 120_00, "TRY")
}
