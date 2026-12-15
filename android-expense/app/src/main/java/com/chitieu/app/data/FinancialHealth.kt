package com.chitieu.app.data

import kotlin.math.roundToInt

/**
 * Điểm sức khỏe tài chính 0–100, tính trên 30 ngày gần nhất:
 *  - Tiết kiệm (35đ):   tỷ lệ để dành = (thu − chi) / thu; đạt 20% trở lên là tối đa.
 *  - Kiểm soát chi (20đ): chi 30 ngày so với trung bình 3 tháng trước; không tăng là tối đa, tăng ≥50% là 0.
 *  - Nợ (25đ):          nợ phải trả so với thu nhập tháng; không nợ là tối đa, ≥3 tháng thu nhập là 0;
 *                       có khoản quá hạn trừ thêm 10đ.
 *  - Quỹ dự phòng (20đ): tài sản ròng đủ trang trải bao nhiêu tháng chi tiêu; ≥3 tháng là tối đa.
 */
object FinancialHealth {
    private const val DAY = 86_400_000L
    private const val WINDOW = 30 * DAY

    data class Inputs(
        val income30: Long,
        val expense30: Long,
        /** Chi trung bình mỗi 30 ngày của 3 khoảng trước đó (chỉ tính khoảng có dữ liệu), null nếu chưa có. */
        val avgPrevExpense: Long?,
        val iOweRemaining: Long,
        val overdueIOwe: Int,
        val netWorth: Long,
        val hasData: Boolean,
    )

    data class Part(val title: String, val points: Int, val max: Int, val detail: String, val tip: String?)

    data class Score(val total: Int, val grade: String, val parts: List<Part>, val hasData: Boolean)

    fun compute(i: Inputs): Score {
        val parts = listOf(savings(i), spending(i), debt(i), buffer(i))
        val total = parts.sumOf { it.points }.coerceIn(0, 100)
        val grade = when {
            !i.hasData -> "Chưa đủ dữ liệu"
            total >= 80 -> "Rất tốt"
            total >= 60 -> "Khá"
            total >= 40 -> "Trung bình"
            else -> "Cần cải thiện"
        }
        return Score(total, grade, parts, i.hasData)
    }

    private fun lerp(x: Double, from: Double, to: Double): Double = ((x - from) / (to - from)).coerceIn(0.0, 1.0)

    private fun savings(i: Inputs): Part {
        if (i.income30 <= 0) return Part(
            "Tiết kiệm", 0, 35, "Chưa có khoản thu trong 30 ngày",
            "Ghi lại các khoản thu để tính được tỷ lệ tiết kiệm.",
        )
        val rate = (i.income30 - i.expense30).toDouble() / i.income30
        val pts = (lerp(rate, 0.0, 0.20) * 35).roundToInt()
        return Part(
            "Tiết kiệm", pts, 35, "Để dành ${(rate * 100).roundToInt()}% thu nhập",
            if (pts < 35) "Mục tiêu: để dành ít nhất 20% thu nhập mỗi tháng." else null,
        )
    }

    private fun spending(i: Inputs): Part {
        val avg = i.avgPrevExpense
        if (avg == null || avg <= 0) return Part(
            "Kiểm soát chi tiêu", 14, 20, "Chưa đủ lịch sử để so sánh",
            "Sau vài tháng dùng WIMM, điểm này sẽ chính xác hơn.",
        )
        val ratio = i.expense30.toDouble() / avg
        val pts = ((1 - lerp(ratio, 1.0, 1.5)) * 20).roundToInt()
        val pct = ((ratio - 1) * 100).roundToInt()
        return Part(
            "Kiểm soát chi tiêu", pts, 20,
            if (pct > 0) "Chi tăng $pct% so với trung bình" else "Chi giảm ${-pct}% so với trung bình",
            if (pts < 20) "Xem tab Tổng kết để biết nhóm chi nào đang tăng." else null,
        )
    }

    private fun debt(i: Inputs): Part {
        if (i.iOweRemaining <= 0) return Part("Nợ", 25, 25, "Không có khoản nợ phải trả", null)
        val burden = if (i.income30 > 0) i.iOweRemaining.toDouble() / i.income30 else Double.MAX_VALUE
        var pts = ((1 - lerp(burden, 0.0, 3.0)) * 25).roundToInt()
        if (i.overdueIOwe > 0) pts = (pts - 10).coerceAtLeast(0)
        val detail = buildString {
            append(if (burden == Double.MAX_VALUE) "Có nợ nhưng chưa có thu nhập" else "Nợ bằng ${"%.1f".format(burden)} tháng thu nhập")
            if (i.overdueIOwe > 0) append(" · ${i.overdueIOwe} khoản quá hạn")
        }
        return Part(
            "Nợ", pts, 25, detail,
            if (i.overdueIOwe > 0) "Ưu tiên trả các khoản đã quá hạn." else "Trả dần nợ để tăng điểm.",
        )
    }

    private fun buffer(i: Inputs): Part {
        val monthly = maxOf(i.expense30, i.avgPrevExpense ?: 0)
        if (i.netWorth <= 0) return Part(
            "Quỹ dự phòng", 0, 20, "Chưa có tài sản tích luỹ",
            "Dành dần một khoản đủ cho 3 tháng chi tiêu.",
        )
        if (monthly <= 0) return Part("Quỹ dự phòng", 20, 20, "Có tích luỹ, chưa phát sinh chi tiêu", null)
        val months = i.netWorth.toDouble() / monthly
        val pts = (lerp(months, 0.0, 3.0) * 20).roundToInt()
        return Part(
            "Quỹ dự phòng", pts, 20, "Đủ chi tiêu ${"%.1f".format(months)} tháng",
            if (pts < 20) "Mục tiêu: tích luỹ đủ 3 tháng chi tiêu." else null,
        )
    }

    suspend fun load(repo: Repository, now: Long = System.currentTimeMillis()): Score {
        fun sums(list: List<Transaction>) =
            list.filter { it.type == TxType.INCOME }.sumOf { it.amount } to list.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
        val cur = repo.transactionsBetween(now - WINDOW, now + 1)
        val (inc, exp) = sums(cur)
        val prev = (1..3).map { k -> repo.transactionsBetween(now - (k + 1) * WINDOW, now - k * WINDOW) }
            .filter { it.isNotEmpty() }
            .map { sums(it).second }
        val debts = repo.debts().filter { it.direction == DebtDirection.I_OWE && !it.settled }
        return compute(
            Inputs(
                income30 = inc,
                expense30 = exp,
                avgPrevExpense = if (prev.isEmpty()) null else prev.sum() / prev.size,
                iOweRemaining = debts.sumOf { it.remaining },
                overdueIOwe = debts.count { it.overdue(now) },
                netWorth = repo.netBefore(now + 1),
                hasData = repo.firstTransactionAt() != null,
            )
        )
    }
}
