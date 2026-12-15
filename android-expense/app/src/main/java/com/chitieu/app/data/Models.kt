package com.chitieu.app.data

enum class TxType { INCOME, EXPENSE }

/** Một khoản thu hoặc chi. Số tiền tính bằng đồng (VND), luôn dương. */
data class Transaction(
    val id: Long = 0,
    val periodId: Long,
    val type: TxType,
    val amount: Long,
    val note: String,
    val createdAt: Long,
    val imagePath: String? = null,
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
) {
    val isOpen get() = endAt == null
}

data class Summary(
    val period: Period,
    val income: Long,
    val expense: Long,
) {
    /** Còn lại = số dư/nợ kỳ trước + tổng thu - tổng chi. */
    val balance: Long get() = period.carryIn + income - expense
}
