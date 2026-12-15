package com.chitieu.app.data

import android.content.ContentValues
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/*
 * Ngân sách & Mục tiêu tiết kiệm.
 * - Ngân sách: hạn mức chi tiêu theo tháng; ngân sách ngày = tháng / số ngày của tháng.
 * - Mục tiêu: "phân bổ" một phần số dư để dành cho mục tiêu. Góp vào mục tiêu KHÔNG tạo giao dịch,
 *   nên không làm thay đổi Thu/Chi/Số dư hiện có.
 */

data class Goal(
    val id: Long = 0,
    val name: String,
    val target: Long,
    val createdAt: Long,
    val deadline: Long?,
    val saved: Long = 0,
) {
    val progress: Float get() = if (target <= 0) 0f else (saved.toFloat() / target).coerceIn(0f, 1f)
    val reached: Boolean get() = saved >= target
}

data class GoalContribution(val id: Long, val goalId: Long, val amount: Long, val at: Long, val note: String)

data class BudgetStatus(
    val monthly: Long,
    val daily: Long,
    val spentMonth: Long,
    val spentToday: Long,
    val daysLeft: Int,
) {
    /** Có thể chi mỗi ngày còn lại để không vượt ngân sách tháng. */
    val dailyRemaining: Long get() = if (daysLeft <= 0) 0 else ((monthly - spentMonth).coerceAtLeast(0) / daysLeft)
}

fun zone(): ZoneId = ZoneId.systemDefault()
fun LocalDate.startMs(): Long = atStartOfDay(zone()).toInstant().toEpochMilli()
fun LocalDate.endMs(): Long = plusDays(1).startMs()
fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone()).toLocalDate()

fun dailyBudget(monthly: Long, day: LocalDate): Long = monthly / YearMonth.from(day).lengthOfMonth()

// ---------------------------------------------------------------- Ngân sách

/** Ngân sách tháng hiện tại (null = chưa đặt hoặc đã tắt). */
suspend fun Repository.currentBudget(): Long? = io { budgetAt(Long.MAX_VALUE) }

/** Ngân sách đã có hiệu lực TRƯỚC thời điểm [beforeMs] (dùng cho nhiệm vụ: đổi ngân sách chỉ tính từ hôm sau). */
internal fun Repository.budgetAt(beforeMs: Long): Long? =
    db.rawQuery("SELECT monthly_amount FROM budgets WHERE set_at<? ORDER BY set_at DESC, id DESC LIMIT 1", arrayOf(beforeMs.toString()))
        .use { if (it.moveToFirst()) it.getLong(0).takeIf { v -> v > 0 } else null }

suspend fun Repository.budgetForMissions(day: LocalDate): Long? = io { budgetAt(day.startMs()) }

/** Đặt ngân sách tháng; 0 = tắt ngân sách. Lưu lịch sử để nhiệm vụ dùng đúng giá trị theo ngày. */
suspend fun Repository.setBudget(monthly: Long, now: Long = System.currentTimeMillis()) = io {
    db.insert("budgets", null, ContentValues().apply { put("monthly_amount", monthly.coerceAtLeast(0)); put("set_at", now) })
}

/** Tổng chi (theo ngày ghi trên giao dịch) trong [from, to). */
internal fun Repository.spentBetween(from: Long, to: Long): Long =
    db.rawQuery(
        "SELECT COALESCE(SUM(amount),0) FROM transactions WHERE type='EXPENSE' AND created_at>=? AND created_at<?",
        arrayOf(from.toString(), to.toString())
    ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

suspend fun Repository.spentOn(day: LocalDate): Long = io { spentBetween(day.startMs(), day.endMs()) }

suspend fun Repository.budgetStatus(today: LocalDate = LocalDate.now(zone())): BudgetStatus? = io {
    val monthly = budgetAt(Long.MAX_VALUE) ?: return@io null
    val ym = YearMonth.from(today)
    BudgetStatus(
        monthly = monthly,
        daily = dailyBudget(monthly, today),
        spentMonth = spentBetween(ym.atDay(1).startMs(), ym.atEndOfMonth().endMs()),
        spentToday = spentBetween(today.startMs(), today.endMs()),
        daysLeft = ym.lengthOfMonth() - today.dayOfMonth + 1,
    )
}

// ---------------------------------------------------------------- Mục tiêu

suspend fun Repository.goals(): List<Goal> = io {
    db.rawQuery(
        """SELECT g.*, COALESCE((SELECT SUM(amount) FROM goal_contributions c WHERE c.goal_id=g.id),0) AS saved
           FROM goals g ORDER BY g.created_at DESC""", null
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(
                Goal(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    target = c.getLong(c.getColumnIndexOrThrow("target")),
                    createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                    deadline = c.getColumnIndexOrThrow("deadline").let { if (c.isNull(it)) null else c.getLong(it) },
                    saved = c.getLong(c.getColumnIndexOrThrow("saved")),
                )
            )
        }
    }
}

suspend fun Repository.saveGoal(g: Goal): Long = io {
    val v = ContentValues().apply {
        put("name", g.name); put("target", g.target); put("created_at", g.createdAt)
        if (g.deadline == null) putNull("deadline") else put("deadline", g.deadline)
    }
    if (g.id == 0L) db.insertOrThrow("goals", null, v) else { db.update("goals", v, "id=?", arrayOf(g.id.toString())); g.id }
}

suspend fun Repository.deleteGoal(id: Long) = io {
    db.delete("goal_contributions", "goal_id=?", arrayOf(id.toString()))
    db.delete("goals", "id=?", arrayOf(id.toString()))
}

/** Góp vào mục tiêu. [amount] có thể âm (rút bớt khỏi mục tiêu). */
suspend fun Repository.contribute(goalId: Long, amount: Long, note: String = "", at: Long = System.currentTimeMillis()): Long = io {
    val id = db.insertOrThrow("goal_contributions", null, ContentValues().apply {
        put("goal_id", goalId); put("amount", amount); put("at", at); put("note", note)
    })
    if (amount > 0) recordEventSync(GameEvent.GOAL_CONTRIB, id, System.currentTimeMillis())
    id
}

suspend fun Repository.contributions(goalId: Long): List<GoalContribution> = io {
    db.rawQuery("SELECT * FROM goal_contributions WHERE goal_id=? ORDER BY at DESC, id DESC", arrayOf(goalId.toString())).use { c ->
        buildList {
            while (c.moveToNext()) add(
                GoalContribution(
                    c.getLong(c.getColumnIndexOrThrow("id")), c.getLong(c.getColumnIndexOrThrow("goal_id")),
                    c.getLong(c.getColumnIndexOrThrow("amount")), c.getLong(c.getColumnIndexOrThrow("at")),
                    c.getString(c.getColumnIndexOrThrow("note")),
                )
            )
        }
    }
}

suspend fun Repository.deleteContribution(id: Long) = io { db.delete("goal_contributions", "id=?", arrayOf(id.toString())) }
