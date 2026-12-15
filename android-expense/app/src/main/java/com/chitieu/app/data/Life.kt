package com.chitieu.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/*
 * WIMM LIFE — lớp game (Version 1.0 Basic). Thiết kế: docs/WIMM_LIFE_V1_DESIGN.md
 * Nguyên tắc: tài chính trước, game sau. Dữ liệu game tách riêng, chỉ đọc tối thiểu dữ liệu tài chính.
 * Mọi con số XP/Gem/ngưỡng cấp là TẠM THỜI.
 */

object GameEvent {
    const val TX_CREATED = "TX_CREATED"           // ref = id giao dịch
    const val REPORT_VIEWED = "REPORT_VIEWED"     // xem Tổng kết ≥5 giây
    const val REPORT_WEEK_VIEWED = "REPORT_WEEK_VIEWED"
    const val BUDGET_VIEWED = "BUDGET_VIEWED"
    const val GOAL_CONTRIB = "GOAL_CONTRIB"       // ref = id lần góp
}

enum class MissionScope { DAILY, WEEKLY }
enum class MissionStatus { LOCKED, AVAILABLE, IN_PROGRESS, COMPLETED, CLAIMED }

data class MissionDef(
    val code: String, val scope: MissionScope, val title: String, val description: String,
    val xp: Int, val gems: Int,
)

data class MissionState(
    val def: MissionDef,
    val key: String,
    val status: MissionStatus,
    val progress: Float,
    val progressText: String,
    val lockedReason: String? = null,
)

data class LevelInfo(val level: Int, val xpIntoLevel: Int, val xpForNext: Int, val stage: String, val totalXp: Int)

data class Wallet(val xp: Int, val gems: Int)

data class LedgerEntry(val key: String, val xp: Int, val gems: Int, val reason: String, val at: Long)

data class ShopItem(val id: String, val name: String, val price: Int)

data class ClaimResult(val granted: Boolean, val levelBefore: Int, val levelAfter: Int)

/** Toàn bộ "sự thật" đã xác thực mà nhiệm vụ cần cho một ngày (tách ra để kiểm thử dễ). */
data class MissionFacts(
    val today: LocalDate,
    val recordedDays: Set<LocalDate>,
    val contributionDays: Set<LocalDate>,
    val reportViewedDays: Set<LocalDate>,
    val weekReportViewedDays: Set<LocalDate>,
    val budgetViewedDays: Set<LocalDate>,
    val hasGoal: Boolean,
    val hasBudgetNow: Boolean,
    /** Ngân sách ngày áp dụng cho hôm qua (null = chưa có hiệu lực). */
    val yesterdayDailyBudget: Long?,
    val yesterdaySpent: Long,
    val claimedKeys: Set<String>,
)

object Life {
    // ------------------------------------------------------------ Định nghĩa (TẠM THỜI)
    val RECORD = MissionDef("RECORD", MissionScope.DAILY, "Ghi chép cẩn thận", "Ghi ít nhất 1 giao dịch hôm nay", 10, 0)
    val CHECKIN = MissionDef("CHECKIN", MissionScope.DAILY, "Check-in", "Xem Tổng kết tài chính", 10, 0)
    val BUDGET = MissionDef("BUDGET", MissionScope.DAILY, "Giữ ngân sách", "Chi tiêu hôm qua trong ngân sách ngày", 20, 0)
    val SAVINGS = MissionDef("SAVINGS", MissionScope.DAILY, "Bước tiết kiệm", "Góp vào một mục tiêu tiết kiệm", 30, 0)
    val DAILY_SET = MissionDef("DAILY_SET", MissionScope.DAILY, "Tiến bộ mỗi ngày", "Hoàn thành 3 nhiệm vụ trong ngày", 20, 10)

    val W_RECORD = MissionDef("W_RECORD", MissionScope.WEEKLY, "5 ngày ghi chép", "Ghi giao dịch vào 5 ngày khác nhau trong tuần", 100, 20)
    val W_REPORT = MissionDef("W_REPORT", MissionScope.WEEKLY, "Xem tổng kết tuần", "Xem Tổng kết ở chế độ Tuần", 50, 10)
    val W_BUDGET = MissionDef("W_BUDGET", MissionScope.WEEKLY, "Xem ngân sách tuần", "Mở màn Ngân sách để rà soát", 50, 10)
    val W_SAVINGS = MissionDef("W_SAVINGS", MissionScope.WEEKLY, "Tiến tới mục tiêu", "Góp vào mục tiêu ở 2 ngày trong tuần", 100, 20)

    val ONBOARDING_XP = 20
    val STREAK_MILESTONES = listOf(3 to 10, 7 to 20, 14 to 30, 30 to 50, 100 to 100) // ngày -> Gem
    val STREAK_NAMES = mapOf(3 to "Thói quen mới", 7 to "Bền bỉ", 14 to "Kỷ luật", 30 to "Nhà vô địch tài chính", 100 to "Huyền thoại WIMM")

    val SHOP = listOf(
        ShopItem("room_ivory", "Phòng ngà", 0),
        ShopItem("room_garden", "Vườn xanh", 30),
        ShopItem("room_sunset", "Hoàng hôn", 50),
        ShopItem("room_night", "Đêm sao", 80),
        ShopItem("room_gold", "Phòng champagne", 150),
    )

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun dailyKey(code: String, d: LocalDate) = "daily:$code:$d"
    fun weeklyKey(code: String, d: LocalDate) = "weekly:$code:${weekStart(d)}"

    // ------------------------------------------------------------ Cấp độ
    /** XP cần để đi từ cấp n lên n+1. */
    fun xpForLevel(n: Int): Int = 100 + 25 * (n - 1)

    fun stageOf(level: Int) = when {
        level <= 5 -> "Baby"
        level <= 10 -> "Young"
        level <= 20 -> "Explorer"
        level <= 30 -> "Adventurer"
        level <= 50 -> "Master"
        else -> "Legend"
    }

    fun levelInfo(totalXp: Int): LevelInfo {
        var level = 1
        var rest = totalXp.coerceAtLeast(0)
        while (rest >= xpForLevel(level)) { rest -= xpForLevel(level); level++ }
        return LevelInfo(level, rest, xpForLevel(level), stageOf(level), totalXp)
    }

    // ------------------------------------------------------------ Chuỗi ngày
    /**
     * Số ngày liên tiếp có ít nhất 1 thói quen hợp lệ, theo giờ địa phương.
     * Hôm nay chưa có hoạt động thì chưa tính là đứt chuỗi. Mỗi tuần (T2–CN) được nghỉ 1 ngày.
     */
    fun streak(activeDays: Set<LocalDate>, today: LocalDate): Int {
        if (activeDays.isEmpty()) return 0
        val earliest = activeDays.min()
        var cur = if (today in activeDays) today else today.minusDays(1)
        var count = 0
        val restUsed = HashSet<LocalDate>()
        while (!cur.isBefore(earliest)) {
            if (cur in activeDays) {
                count++
            } else {
                val wk = weekStart(cur)
                if (count == 0 || wk in restUsed) break
                restUsed += wk
            }
            cur = cur.minusDays(1)
        }
        return count
    }

    // ------------------------------------------------------------ Nhiệm vụ
    private fun state(def: MissionDef, key: String, claimed: Set<String>, done: Boolean, progress: Float, text: String) =
        MissionState(
            def, key,
            when {
                key in claimed -> MissionStatus.CLAIMED
                done -> MissionStatus.COMPLETED
                progress > 0f -> MissionStatus.IN_PROGRESS
                else -> MissionStatus.AVAILABLE
            },
            if (done) 1f else progress, text,
        )

    private fun locked(def: MissionDef, key: String, reason: String) =
        MissionState(def, key, MissionStatus.LOCKED, 0f, "", reason)

    fun evaluateDaily(f: MissionFacts): List<MissionState> {
        val d = f.today
        val c = f.claimedKeys
        val list = mutableListOf<MissionState>()
        list += state(RECORD, dailyKey(RECORD.code, d), c, d in f.recordedDays, 0f, if (d in f.recordedDays) "Đã ghi" else "0/1")
        list += state(CHECKIN, dailyKey(CHECKIN.code, d), c, d in f.reportViewedDays, 0f, if (d in f.reportViewedDays) "Đã xem" else "Chưa xem")
        val y = d.minusDays(1)
        list += when {
            !f.hasBudgetNow -> locked(BUDGET, dailyKey(BUDGET.code, y), "Đặt ngân sách để mở")
            f.yesterdayDailyBudget == null -> locked(BUDGET, dailyKey(BUDGET.code, y), "Ngân sách có hiệu lực từ ngày mai")
            else -> {
                val ok = f.yesterdaySpent <= f.yesterdayDailyBudget
                if (ok) state(BUDGET, dailyKey(BUDGET.code, y), c, true, 1f, "Hôm qua trong ngân sách")
                else MissionState(BUDGET, dailyKey(BUDGET.code, y), if (dailyKey(BUDGET.code, y) in c) MissionStatus.CLAIMED else MissionStatus.AVAILABLE, 0f, "Hôm qua chi nhiều hơn dự kiến. Không sao, hôm nay mình thử lại nhé")
            }
        }
        list += if (!f.hasGoal) locked(SAVINGS, dailyKey(SAVINGS.code, d), "Tạo mục tiêu tiết kiệm để mở")
        else state(SAVINGS, dailyKey(SAVINGS.code, d), c, d in f.contributionDays, 0f, if (d in f.contributionDays) "Đã góp" else "0/1")

        val eligible = list.filter { it.status != MissionStatus.LOCKED }
        val done = eligible.count { it.status == MissionStatus.COMPLETED || it.status == MissionStatus.CLAIMED }
        val setKey = dailyKey(DAILY_SET.code, d)
        list += if (eligible.size < 3) locked(DAILY_SET, setKey, "Cần ít nhất 3 nhiệm vụ đang mở")
        else state(DAILY_SET, setKey, c, done >= 3, done / 3f, "${minOf(done, 3)}/3")
        return list
    }

    fun evaluateWeekly(f: MissionFacts): List<MissionState> {
        val ws = weekStart(f.today)
        val inWeek = { days: Set<LocalDate> -> days.count { !it.isBefore(ws) && !it.isAfter(f.today) } }
        val c = f.claimedKeys
        val rec = inWeek(f.recordedDays)
        val contrib = inWeek(f.contributionDays)
        val list = mutableListOf<MissionState>()
        list += state(W_RECORD, weeklyKey(W_RECORD.code, f.today), c, rec >= 5, rec / 5f, "${minOf(rec, 5)}/5 ngày")
        val wr = inWeek(f.weekReportViewedDays) > 0
        list += state(W_REPORT, weeklyKey(W_REPORT.code, f.today), c, wr, 0f, if (wr) "Đã xem" else "Chưa xem")
        list += if (!f.hasBudgetNow) locked(W_BUDGET, weeklyKey(W_BUDGET.code, f.today), "Đặt ngân sách để mở")
        else inWeek(f.budgetViewedDays).let { state(W_BUDGET, weeklyKey(W_BUDGET.code, f.today), c, it > 0, 0f, if (it > 0) "Đã xem" else "Chưa xem") }
        list += if (!f.hasGoal) locked(W_SAVINGS, weeklyKey(W_SAVINGS.code, f.today), "Tạo mục tiêu tiết kiệm để mở")
        else state(W_SAVINGS, weeklyKey(W_SAVINGS.code, f.today), c, contrib >= 2, contrib / 2f, "${minOf(contrib, 2)}/2 ngày")
        return list
    }
}

// ================================================================ Lưu trữ (trên Repository)

/** Ghi sự kiện game (chỉ khi WIMM LIFE đang bật). Không lưu số tiền. */
suspend fun Repository.recordEvent(type: String, ref: Long? = null, at: Long = System.currentTimeMillis()) = io { recordEventSync(type, ref, at) }

internal fun Repository.recordEventSync(type: String, ref: Long?, at: Long) {
    if (!AppSettings.lifeEnabled) return
    db.insert("game_events", null, ContentValues().apply {
        put("type", type); if (ref == null) putNull("ref") else put("ref", ref); put("at", at)
    })
}

private fun Repository.eventDays(type: String, join: String? = null): Set<LocalDate> {
    val sql = when (join) {
        "tx" -> "SELECT e.at FROM game_events e JOIN transactions t ON t.id=e.ref WHERE e.type=?"
        "contrib" -> "SELECT e.at FROM game_events e JOIN goal_contributions g ON g.id=e.ref WHERE e.type=? AND g.amount>0"
        else -> "SELECT at FROM game_events WHERE type=?"
    }
    return db.rawQuery(sql, arrayOf(type)).use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0).toLocalDate()) } }
}

fun Repository.claimedKeysSync(): Set<String> =
    db.rawQuery("SELECT reward_key FROM reward_ledger", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

suspend fun Repository.missionFacts(today: LocalDate = LocalDate.now(zone())): MissionFacts = io {
    val y = today.minusDays(1)
    MissionFacts(
        today = today,
        // Giao dịch đã xoá không còn được tính (JOIN với bảng hiện tại)
        recordedDays = eventDays(GameEvent.TX_CREATED, "tx"),
        contributionDays = eventDays(GameEvent.GOAL_CONTRIB, "contrib"),
        reportViewedDays = eventDays(GameEvent.REPORT_VIEWED) + eventDays(GameEvent.REPORT_WEEK_VIEWED),
        weekReportViewedDays = eventDays(GameEvent.REPORT_WEEK_VIEWED),
        budgetViewedDays = eventDays(GameEvent.BUDGET_VIEWED),
        hasGoal = db.rawQuery("SELECT 1 FROM goals LIMIT 1", null).use { it.moveToFirst() },
        hasBudgetNow = budgetAt(Long.MAX_VALUE) != null,
        yesterdayDailyBudget = budgetAt(y.startMs())?.let { dailyBudget(it, y) },
        yesterdaySpent = spentBetween(y.startMs(), y.endMs()),
        claimedKeys = claimedKeysSync(),
    )
}

/** Các ngày có thói quen hợp lệ (cho chuỗi ngày). */
fun MissionFacts.activeDays(): Set<LocalDate> = recordedDays + contributionDays + reportViewedDays + budgetViewedDays

suspend fun Repository.wallet(): Wallet = io {
    db.rawQuery("SELECT COALESCE(SUM(xp),0), COALESCE(SUM(gems),0) FROM reward_ledger", null).use {
        it.moveToFirst(); Wallet(it.getInt(0), it.getInt(1))
    }
}

suspend fun Repository.ledger(): List<LedgerEntry> = io {
    db.rawQuery("SELECT * FROM reward_ledger ORDER BY at DESC, id DESC", null).use { c ->
        buildList {
            while (c.moveToNext()) add(
                LedgerEntry(
                    c.getString(c.getColumnIndexOrThrow("reward_key")), c.getInt(c.getColumnIndexOrThrow("xp")),
                    c.getInt(c.getColumnIndexOrThrow("gems")), c.getString(c.getColumnIndexOrThrow("reason")),
                    c.getLong(c.getColumnIndexOrThrow("at")),
                )
            )
        }
    }
}

/**
 * Ghi phần thưởng một cách idempotent: key đã tồn tại thì không ghi lần hai.
 * Trả về true nếu thực sự được cộng.
 */
internal fun Repository.grantSync(key: String, xp: Int, gems: Int, reason: String, at: Long): Boolean = try {
    db.insertOrThrow("reward_ledger", null, ContentValues().apply {
        put("reward_key", key); put("xp", xp); put("gems", gems); put("reason", reason); put("at", at)
    }) > 0
} catch (_: SQLiteConstraintException) {
    false
}

suspend fun Repository.grant(key: String, xp: Int, gems: Int, reason: String, at: Long = System.currentTimeMillis()): Boolean =
    io { grantSync(key, xp, gems, reason, at) }

private fun Repository.totalXpSync(): Int =
    db.rawQuery("SELECT COALESCE(SUM(xp),0) FROM reward_ledger", null).use { it.moveToFirst(); it.getInt(0) }

/**
 * Nhận thưởng nhiệm vụ: kiểm tra lại điều kiện bằng dữ liệu thật ngay lúc nhận
 * (không tin vào nút bấm), rồi ghi sổ cái trong một transaction.
 */
suspend fun Repository.claim(code: String, today: LocalDate = LocalDate.now(zone())): ClaimResult {
    val f = missionFacts(today)
    val m = (Life.evaluateDaily(f) + Life.evaluateWeekly(f)).firstOrNull { it.def.code == code }
        ?: return ClaimResult(false, 0, 0)
    return io {
        val before = Life.levelInfo(totalXpSync()).level
        if (m.status != MissionStatus.COMPLETED) return@io ClaimResult(false, before, before)
        db.beginTransaction()
        try {
            val ok = grantSync(m.key, m.def.xp, m.def.gems, m.def.title, System.currentTimeMillis())
            db.setTransactionSuccessful()
            ClaimResult(ok, before, Life.levelInfo(totalXpSync()).level)
        } finally {
            db.endTransaction()
        }
    }
}

/** Trao các mốc chuỗi ngày đã đạt (tự động, mỗi mốc một lần). Trả về các mốc vừa đạt. */
suspend fun Repository.grantStreakMilestones(streak: Int): List<Int> = io {
    Life.STREAK_MILESTONES.filter { (days, _) -> streak >= days }
        .filter { (days, gems) -> grantSync("streak:$days", 0, gems, "Chuỗi $days ngày · ${Life.STREAK_NAMES[days]}", System.currentTimeMillis()) }
        .map { it.first }
}

// ------------------------------------------------------------ Hồ sơ Wimmi & cửa hàng

suspend fun Repository.profile(k: String): String? = io {
    db.rawQuery("SELECT v FROM game_profile WHERE k=?", arrayOf(k)).use { if (it.moveToFirst()) it.getString(0) else null }
}

suspend fun Repository.setProfile(k: String, v: String) = io {
    db.insertWithOnConflict("game_profile", null, ContentValues().apply { put("k", k); put("v", v) }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
}

suspend fun Repository.ownedItems(): Set<String> = io {
    db.rawQuery("SELECT reward_key FROM reward_ledger WHERE reward_key LIKE 'shop:%'", null).use { c ->
        buildSet { add("room_ivory"); while (c.moveToNext()) add(c.getString(0).removePrefix("shop:")) }
    }
}

/** Mua vật phẩm bằng Gem (không bao giờ bằng tiền thật). Trả về lý do lỗi hoặc null nếu thành công. */
suspend fun Repository.buy(item: ShopItem): String? = io {
    db.beginTransaction()
    try {
        val gems = db.rawQuery("SELECT COALESCE(SUM(gems),0) FROM reward_ledger", null).use { it.moveToFirst(); it.getInt(0) }
        val owned = db.rawQuery("SELECT 1 FROM reward_ledger WHERE reward_key=?", arrayOf("shop:${item.id}")).use { it.moveToFirst() }
        when {
            item.price <= 0 -> null
            owned -> "Bạn đã có vật phẩm này"
            gems < item.price -> "Chưa đủ Gem"
            !grantSync("shop:${item.id}", 0, -item.price, "Mua ${item.name}", System.currentTimeMillis()) -> "Bạn đã có vật phẩm này"
            else -> null
        }.also { db.setTransactionSuccessful() }
    } finally {
        db.endTransaction()
    }
}

/** Xoá toàn bộ dữ liệu game. Dữ liệu tài chính (giao dịch, kỳ, nợ, ngân sách, mục tiêu) giữ nguyên. */
suspend fun Repository.resetGame() = io {
    db.delete("game_events", null, null)
    db.delete("reward_ledger", null, null)
    db.delete("game_profile", null, null)
}
