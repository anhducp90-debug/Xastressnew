package com.chitieu.app.ui

import com.chitieu.app.I18n
import com.chitieu.app.t
import com.chitieu.app.tk
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Transaction
import com.chitieu.app.data.TxType
import java.util.Calendar

enum class ReportKind(private val labelKey: String, private val previousKey: String) {
    WEEK(tk("Tuần"), tk("tuần trước")),
    MONTH(tk("Tháng"), tk("tháng trước"));

    val label: String get() = t(labelKey)
    val previousLabel: String get() = t(previousKey)
}

/** Khoảng thời gian [start, end) của một tuần (thứ Hai–Chủ nhật) hoặc một tháng, theo giờ máy. */
data class ReportRange(val kind: ReportKind, val start: Long, val end: Long) {
    fun shift(n: Int): ReportRange = ofTime(kind, Calendar.getInstance().apply {
        timeInMillis = start
        if (kind == ReportKind.WEEK) add(Calendar.WEEK_OF_YEAR, n) else add(Calendar.MONTH, n)
    }.timeInMillis)

    companion object {
        fun ofTime(kind: ReportKind, time: Long): ReportRange {
            val c = Calendar.getInstance().apply {
                firstDayOfWeek = Calendar.MONDAY
                timeInMillis = time
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (kind == ReportKind.WEEK) {
                    val dow = get(Calendar.DAY_OF_WEEK)
                    add(Calendar.DAY_OF_MONTH, -((dow - Calendar.MONDAY + 7) % 7))
                } else {
                    set(Calendar.DAY_OF_MONTH, 1)
                }
            }
            val start = c.timeInMillis
            if (kind == ReportKind.WEEK) c.add(Calendar.DAY_OF_MONTH, 7) else c.add(Calendar.MONTH, 1)
            return ReportRange(kind, start, c.timeInMillis)
        }
    }
}

data class CategoryAmount(val category: Category, val amount: Long, val previous: Long) {
    val increase: Long get() = amount - previous
}

data class Report(
    val range: ReportRange,
    val income: Long,
    val expense: Long,
    val prevIncome: Long,
    val prevExpense: Long,
    /** Chi theo danh mục, lớn nhất trước. */
    val byCategory: List<CategoryAmount>,
    val largest: Transaction?,
    /** Nhóm chi tăng nhiều nhất so với kỳ trước (chỉ nhóm thực sự tăng). */
    val risers: List<CategoryAmount>,
    /** Tài sản ròng ghi nhận trong WIMM tại cuối khoảng: tổng thu − tổng chi từ trước đến nay. */
    val netWorth: Long,
    val transactionCount: Int,
) {
    val netChange: Long get() = income - expense
}

object ReportBuilder {
    fun build(
        range: ReportRange,
        current: List<Transaction>,
        previous: List<Transaction>,
        netWorthAtEnd: Long,
    ): Report {
        fun expenseByCat(list: List<Transaction>) = list.filter { it.type == TxType.EXPENSE }
            .groupBy { categoryOf(it.type, it.note) }
            .mapValues { (_, v) -> v.sumOf { it.amount } }
        val cur = expenseByCat(current)
        val prev = expenseByCat(previous)
        val cats = cur.map { (k, v) -> CategoryAmount(k, v, prev[k] ?: 0) }.sortedByDescending { it.amount }
        // Kỳ trước chưa có dữ liệu thì không so sánh được
        val risers = if (previous.isEmpty()) emptyList() else
            cats.filter { it.increase > 0 }.sortedByDescending { it.increase }.take(3)
        return Report(
            range = range,
            income = current.filter { it.type == TxType.INCOME }.sumOf { it.amount },
            expense = current.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
            prevIncome = previous.filter { it.type == TxType.INCOME }.sumOf { it.amount },
            prevExpense = previous.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
            byCategory = cats,
            largest = current.filter { it.type == TxType.EXPENSE }.maxByOrNull { it.amount },
            risers = risers,
            netWorth = netWorthAtEnd,
            transactionCount = current.size,
        )
    }

    suspend fun load(repo: Repository, range: ReportRange): Report {
        val prevRange = range.shift(-1)
        return build(
            range,
            repo.transactionsBetween(range.start, range.end),
            repo.transactionsBetween(prevRange.start, prevRange.end),
            repo.netBefore(range.end),
        )
    }

    /** Thu/chi của [count] khoảng gần nhất (cũ → mới) cho biểu đồ. */
    suspend fun trend(repo: Repository, last: ReportRange, count: Int = 6): List<Pair<ReportRange, Pair<Long, Long>>> =
        (count - 1 downTo 0).map { i ->
            val r = last.shift(-i)
            val txs = repo.transactionsBetween(r.start, r.end)
            r to (txs.filter { it.type == TxType.INCOME }.sumOf { it.amount } to
                txs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount })
        }
}

/** "08/12 – 14/12" hoặc "Tháng 12/2026" (tiếng Việt) / "December 2026" (ngôn ngữ khác, theo CLDR). */
fun ReportRange.title(): String = if (kind == ReportKind.WEEK) {
    "${shortDate(start)} – ${shortDate(end - 1)}"
} else if (I18n.lang == I18n.SOURCE) {
    val c = Calendar.getInstance().apply { timeInMillis = start }
    "Tháng ${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.YEAR)}"
} else {
    pattern("LLLLyyyy", start).replaceFirstChar { it.titlecase(I18n.locale) }
}

/** Nhãn ngắn dưới cột biểu đồ. */
fun ReportRange.shortLabel(): String = if (kind == ReportKind.WEEK) shortDate(start) else if (I18n.lang == I18n.SOURCE) {
    val c = Calendar.getInstance().apply { timeInMillis = start }
    "T${c.get(Calendar.MONTH) + 1}"
} else {
    pattern("LLL", start).trimEnd('.').replaceFirstChar { it.titlecase(I18n.locale) }
}

private fun pattern(skeleton: String, ms: Long): String =
    java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(I18n.locale, skeleton), I18n.locale).format(java.util.Date(ms))

private fun shortDate(ms: Long): String = if (I18n.lang == I18n.SOURCE) {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    "%02d/%02d".format(c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1)
} else pattern("ddMM", ms)

/** Phần trăm thay đổi so với kỳ trước, null nếu kỳ trước bằng 0. */
fun percentChange(now: Long, before: Long): Int? =
    if (before == 0L) null else (((now - before) * 100.0) / before).let { Math.round(it).toInt() }
