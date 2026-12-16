package com.chitieu.app.data

/**
 * Từ khoá và ký hiệu tiền tệ dùng để đọc thông báo ngân hàng ở nhiều quốc gia.
 * Muốn hỗ trợ thêm ngân hàng/ngôn ngữ: bổ sung từ khoá vào các danh sách dưới đây (viết thường).
 *
 * Ngôn ngữ hiện có: Việt, Anh, Nga, Ukraina, Tây Ban Nha, Bồ Đào Nha, Pháp, Đức, Ý, Ba Lan, Thổ Nhĩ Kỳ,
 * Indonesia/Malaysia, Thái, Trung, Nhật, Hàn, Kazakhstan (tiếng Nga), Ấn Độ (tiếng Anh).
 */
object BankLexicon {

    /** Mã ISO 4217 (viết HOA trong tin nhắn): USD, EUR, RUB, INR… */
    val ISO_CODES: Set<String> = runCatching { java.util.Currency.getAvailableCurrencies().map { it.currencyCode }.toSet() }
        .getOrDefault(emptySet()) + setOf("VND", "RUB", "USD", "EUR")

    /** Ký hiệu đứng TRƯỚC số (viết thường) -> mã ISO ("" = không rõ, VD "$" có thể là USD/CAD/AUD…). */
    val PREFIX_SYMBOLS: List<Pair<String, String>> = listOf(
        "us$" to "USD", "hk$" to "HKD", "nz$" to "NZD", "mx$" to "MXN", "a$" to "AUD", "c$" to "CAD", "s$" to "SGD",
        "r$" to "BRL", "人民币" to "CNY", "rmb" to "CNY", "$" to "", "€" to "EUR", "£" to "GBP", "¥" to "", "₩" to "KRW", "₹" to "INR", "rs." to "INR",
        "rs" to "INR", "rp." to "IDR", "rp" to "IDR", "₫" to "VND", "₽" to "RUB", "₴" to "UAH", "₸" to "KZT",
        "₺" to "TRY", "₱" to "PHP", "฿" to "THB", "rm" to "MYR", "₪" to "ILS", "₦" to "NGN", "₾" to "GEL", "₼" to "AZN",
        "vnd" to "VND", "usd" to "USD", "eur" to "EUR", "rub" to "RUB",
    ).sortedByDescending { it.first.length }

    /** Ký hiệu đứng SAU số (viết thường). */
    val SUFFIX_SYMBOLS: List<Pair<String, String>> = listOf(
        // Việt Nam
        "vnđ" to "VND", "vnd" to "VND", "₫" to "VND", "đ" to "VND", "d" to "VND",
        // Nga, Ukraina, Kazakhstan, Trung Á
        "рублей" to "RUB", "рубля" to "RUB", "рубль" to "RUB", "руб." to "RUB", "руб" to "RUB", "р." to "RUB", "р" to "RUB", "₽" to "RUB",
        "rub" to "RUB", "грн." to "UAH", "грн" to "UAH", "₴" to "UAH", "тенге" to "KZT", "тг" to "KZT", "₸" to "KZT",
        "сум" to "UZS", "сом" to "KGS", "₾" to "GEL", "₼" to "AZN",
        // Châu Âu
        "€" to "EUR", "eur" to "EUR", "£" to "GBP", "zł" to "PLN", "zl" to "PLN", "kč" to "CZK", "kc" to "CZK",
        "ft" to "HUF", "lei" to "RON", "kr." to "", "kr" to "", "tl" to "TRY", "₺" to "TRY",
        // Châu Á
        "円" to "JPY", "人民币" to "CNY", "元" to "CNY", "块" to "CNY", "원" to "KRW", "₩" to "KRW", "บาท" to "THB", "฿" to "THB",
        "₹" to "INR", "rs" to "INR", "₱" to "PHP", "₪" to "ILS", "dhs" to "", "dh" to "",
        // Chung
        "$" to "", "usd" to "USD", "¥" to "",
    ).sortedByDescending { it.first.length }

    /** Không phải giao dịch: mã OTP, mật khẩu, quảng cáo, chào mời vay. */
    val SKIP = listOf(
        "otp", "verification code", "security code", "one-time", "one time password", "passcode", "do not share",
        "mã xác thực", "ma xac thuc", "mã xác nhận", "ma xac nhan", "khuyến mãi", "khuyen mai", "ưu đãi", "uu dai",
        "voucher", "giảm giá", "giam gia", "mã giảm", "ma giam",
        "код подтверждения", "никому не сообщайте", "не сообщайте", "пароль", "код:", "одобрен кредит", "одобрена кредит",
        "предварительно одобрен", "кредитный лимит", "акция", "скидк", "промокод", "код підтвердження",
        "código de verificación", "código de seguridad", "no compartas", "código de verificação", "não compartilhe",
        "code de vérification", "ne partagez", "bestätigungscode", "sicherheitscode", "codice di verifica",
        "kod weryfikacyjny", "doğrulama kodu", "kode otp", "kode verifikasi", "jangan berikan", "รหัส otp",
        "验证码", "校验码", "認証コード", "確認コード", "ワンタイムパスワード", "인증번호", "인증 번호",
        "pre-approved", "preapproved", "you are eligible", "promo code", "% off",
    )

    /** Từ khoá tiền VÀO. */
    val INCOME = listOf(
        // Tiếng Việt
        "nhận được", "nhan duoc", "vừa nhận", "vua nhan", "đã nhận", "da nhan", "nhận tiền", "nhan tien", "báo có", "bao co",
        "ghi có", "ghi co", "được cộng", "duoc cong", "cộng tiền", "cong tien", "hoàn tiền", "hoan tien",
        // English
        "received", "credited", "credit of", "deposit", "deposited", "incoming", "refund", "you got", "salary", "payroll",
        "cashback", "money in", "has been added", "transfer from", "reversal",
        // Русский / Українська
        "зачисление", "зачислен", "поступление", "поступил", "пополнение", "входящий перевод", "перевод от", "перевод из",
        "по сбп от", "вам перевел", "вам перевёл", "получен", "возврат", "отмена покупки", "отмена операции", "кэшбэк", "кешбэк",
        "зарплат", "аванс", "зарахування", "надходження", "поповнення",
        // Español / Português
        "recibido", "recibiste", "abono", "depósito", "ingreso", "transferencia recibida", "reembolso", "devolución",
        "recebido", "recebeu", "pix recebido", "crédito em conta", "transferência recebida", "estorno",
        // Français / Deutsch / Italiano
        "reçu", "virement reçu", "crédit de", "remboursement", "erhalten", "gutschrift", "eingang", "zahlungseingang",
        "rückerstattung", "ricevuto", "accredito", "bonifico ricevuto", "rimborso",
        // Polski / Türkçe
        "otrzymano", "wpływ", "uznanie", "zwrot", "gelen", "yatırıldı", "alındı", "gelen havale", "iade",
        // Indonesia / Melayu / ไทย
        "diterima", "dana masuk", "masuk", "transfer masuk", "ได้รับ", "เงินเข้า", "รับเงิน", "โอนเข้า",
        // 中文 / 日本語 / 한국어
        "入账", "收入", "收到", "到账", "存入", "退款", "入金", "振込入金", "受取", "払戻", "입금", "받음", "환불", "취소", "取消", "cancelled", "canceled",
    )

    /** Từ khoá tiền RA. */
    val EXPENSE = listOf(
        // Tiếng Anh dạng ngắn: "£12.99 at Tesco", "You made a $45.20 transaction"
        " at ", "transaction", "made a",
        // Tiếng Việt
        "thanh toán", "thanh toan", "bị trừ", "bi tru", "trừ tiền", "tru tien", "đã chuyển", "da chuyen",
        "chuyển tiền thành công", "chuyen tien thanh cong", "chuyển đi", "chuyen di", "rút tiền", "rut tien", "báo nợ", "bao no",
        "ghi nợ", "ghi no",
        // English
        "debited", "debit of", "paid", "payment", "spent", "purchase", "you sent", "withdrawal", "withdrawn", "charged",
        "transaction at", "card used", "money out", "transfer to", "transfer",
        // Русский / Українська
        "покупка", "оплата", "списание", "списан", "выдача", "снятие", "перевод", "платёж", "платеж", "автоплатёж", "автоплатеж",
        "комиссия", "погашение", "списання", "оплата карткою", "переказ",
        // Español / Português
        "compra", "pago", "cargo", "retiro", "débito", "transferencia", "pagamento", "pix enviado", "saque", "transferência enviada",
        // Français / Deutsch / Italiano
        "achat", "paiement", "débit", "retrait", "prélèvement", "virement", "zahlung", "kauf", "abbuchung", "lastschrift",
        "abhebung", "überweisung", "kartenzahlung", "acquisto", "pagamento con carta", "addebito", "prelievo", "bonifico",
        // Polski / Türkçe
        "płatność", "zapłacono", "transakcja kartą", "obciążenie", "wypłata", "przelew", "ödeme", "harcama", "çekildi",
        "alışveriş", "havale",
        // Indonesia / Melayu / ไทย
        "pembayaran", "pembelian", "tarik tunai", "transfer keluar", "debet", "bayar", "ชำระ", "จ่าย", "ถอน", "โอนออก", "ใช้จ่าย",
        // 中文 / 日本語 / 한국어
        "支出", "消费", "支付", "扣款", "转出", "取款", "出金", "支払", "引落", "ご利用", "利用額", "출금", "결제", "승인", "이체",
    )

    /** Từ "chuyển khoản" chung chung: là chi, trừ khi có dấu hiệu "từ ai đó" ([FROM_HINTS]) hoặc từ khoá thu. */
    val WEAK_TRANSFER = setOf(
        "перевод", "переказ", "transfer", "transferencia", "virement", "überweisung", "bonifico", "przelew", "havale",
    )
    val FROM_HINTS = listOf(" from ", " от ", " из ", " від ", " từ ", " von ", " dari ", " od ")

    /** Số dư (không phải số tiền giao dịch). */
    val BALANCE = listOf(
        "số dư", "so du", "sd:", "sd ", "sodu", "balance", "bal:", "avl", "avail", "available", "баланс", "остаток", "доступно",
        "залишок", "saldo", "disponible", "disponível", "solde", "kontostand", "verfügbar", "disponibile", "bakiye",
        "ยอดคงเหลือ", "ยอดเงิน", "余额", "残高", "잔액", "sisa saldo",
    )

    /** "Nội dung: …" — phần ghi chú chuyển khoản. */
    val NOTE_KEYS = Regex(
        """(?iu)(?:\bND|nội dung|noi dung|lời nhắn|loi nhan|tin nhắn|description|desc|memo|message|note|reference|ref|details|""" +
            """сообщение|комментарий|назначение|призначення|коментар|concepto|motivo|descripción|referencia|libellé|motif|objet|""" +
            """verwendungszweck|zweck|betreff|causale|descrizione|descrição|mensagem|histórico|keterangan|berita|catatan|""" +
            """tytułem|tytuł|açıklama|備考|摘要|备注|附言|用途|메모|내용)\s*[:：]\s*([^|\n]+)"""
    )
}
