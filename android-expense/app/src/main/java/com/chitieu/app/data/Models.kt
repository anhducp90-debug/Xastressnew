package com.chitieu.app.data

enum class TxType { INCOME, EXPENSE }

/** Một khoản thu hoặc chi. Số tiền lưu theo đơn vị 1/100 của tiền tệ (VD 1.000 đ = 100000), luôn dương. */
data class Transaction(
    val id: Long = 0,
    val periodId: Long,
    val type: TxType,
    val amount: Long,
    val note: String,
    val createdAt: Long,
    val imagePath: String? = null,
    /** Ví chứa khoản này; 0 = ví mặc định. */
    val walletId: Long = 0,
)

/**
 * Một kỳ quyết toán.
 * [carryIn]: số dư (dương) hoặc nợ (âm) chuyển từ kỳ trước sang.
 * Khi kỳ đã đóng: [endAt] khác null, các tổng được chốt lại.
 */
data class Period(
    val id: Long,
    val startAt: Long,
    val endAt: Long?,
    val carryIn: Long,
    val totalIncome: Long = 0,
    val totalExpense: Long = 0,
    val balance: Long = 0,
    val carriedOver: Boolean = false,
    /** Ví của kỳ (mỗi ví có kỳ quyết toán riêng); 0 = tổng các ví. */
    val walletId: Long = 0,
) {
    val isOpen get() = endAt == null
}

data class Summary(
    val period: Period,
    val income: Long,
    val expense: Long,
    /** Tiền chuyển giữa các ví trong kỳ (vào − ra) + số dư ban đầu của ví nếu là kỳ đầu tiên. */
    val adjust: Long = 0,
) {
    /** Còn lại = số dư/nợ kỳ trước + tổng thu - tổng chi (+ chuyển ví / số dư đầu). */
    val balance: Long get() = period.carryIn + income - expense + adjust
}

/** Giao dịch đọc được từ thông báo, đang chờ xác nhận. */
data class Pending(
    val id: Long,
    val packageName: String,
    val appLabel: String,
    val type: TxType,
    val amount: Long,
    val note: String,
    val rawText: String,
    val postedAt: Long,
)

enum class DebtDirection { OWED_TO_ME, I_OWE }

/** Khoản nợ: [amount] là số gốc, [paid] là tổng đã trả. */
data class Debt(
    val id: Long = 0,
    val direction: DebtDirection,
    val person: String,
    val amount: Long,
    val note: String,
    val createdAt: Long,
    val dueAt: Long?,
    val paid: Long = 0,
) {
    val remaining: Long get() = (amount - paid).coerceAtLeast(0)
    val settled: Boolean get() = paid >= amount
    fun overdue(now: Long = System.currentTimeMillis()) = !settled && dueAt != null && dueAt < now
}

data class DebtPayment(val id: Long, val debtId: Long, val amount: Long, val paidAt: Long, val note: String)
