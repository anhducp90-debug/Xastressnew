package com.chitieu.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import com.chitieu.app.life.Catalog
import com.chitieu.app.life.CharacterDef
import com.chitieu.app.life.ItemDef
import com.chitieu.app.life.StageDef
import com.chitieu.app.life.Unlock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/*
 * WIMM LIFE — engine game. Cấu hình lấy từ gói WIMM_LIFE_Production_Ready_v3 (missions.json, economy.json,
 * characters.json, items.json). Nhiệm vụ bổ sung của WIMM có ID "wimm_*". Định nghĩa còn thiếu trong gói
 * (nhiệm vụ mở khoá unlock_*, thành tựu) là TẠM THỜI — xem docs/WIMM_LIFE_V1_DESIGN.md.
 * Nguyên tắc: game chỉ đọc tối thiểu dữ liệu tài chính và không bao giờ sửa dữ liệu thu chi.
 */

object GameEvent {
    const val TX_CREATED = "TX_CREATED"           // finance.transaction.validated (ref = id giao dịch)
    const val REPORT_VIEWED = "REPORT_VIEWED"     // finance.overview.reviewed
    const val REPORT_WEEK_VIEWED = "REPORT_WEEK_VIEWED"
    const val BUDGET_VIEWED = "BUDGET_VIEWED"     // finance.budget.reviewed
    const val GOAL_CONTRIB = "GOAL_CONTRIB"       // ref = id lần góp
}

enum class MissionStatus { LOCKED, AVAILABLE, IN_PROGRESS, COMPLETED, CLAIMED }

/** cadence: daily | weekly | monthly | milestone | unlock */
data class MissionDef(
    val id: String, val cadence: String, val title: String, val description: String,
    val xp: Int, val gems: Int, val fromPack: Boolean,
)

data class MissionState(
    val def: MissionDef,
    val key: String,
    val status: MissionStatus,
    val progress: Float,
    val progressText: String,
    val lockedReason: String? = null,
    /** Nhân vật được mở khoá khi nhận (nhiệm vụ unlock_*). */
    val unlocksCharacter: String? = null,
)

data class LevelInfo(val level: Int, val xpIntoLevel: Int, val xpForNext: Int, val totalXp: Int) {
    val maxed get() = xpForNext <= 0
}

data class GameWallet(val xp: Int, val gems: Int)
data class LedgerEntry(val key: String, val xp: Int, val gems: Int, val reason: String, val at: Long)
data class ShopItem(val id: String, val name: String, val price: Int)

data class AchievementDef(val id: String, val title: String, val description: String, val gems: Int)
data class AchievementState(val def: AchievementDef, val earnedAt: Long?)

data class ClaimResult(
    val granted: Boolean,
    val playerLevelBefore: Int = 0, val playerLevelAfter: Int = 0,
    val petLevelBefore: Int = 0, val petLevelAfter: Int = 0,
    val stageBefore: String = "", val stageAfter: String = "",
    val capped: Boolean = false,
    val unlockedCharacter: String? = null,
) {
    val evolved get() = stageAfter.isNotEmpty() && stageAfter != stageBefore
}

data class GoalFact(val id: Long, val createdAt: Long, val saved: Long, val target: Long)

/** "Sự thật" đã xác thực mà nhiệm vụ cần (tách riêng để kiểm thử). */
data class MissionFacts(
    val today: LocalDate,
    val recordedDays: Set<LocalDate>,
    val contributionDays: Set<LocalDate>,
    val reportViewedDays: Set<LocalDate>,
    val weekReportViewedDays: Set<LocalDate>,
    val budgetViewedDays: Set<LocalDate>,
    val goals: List<GoalFact>,
    val hasBudgetNow: Boolean,
    val yesterdayDailyBudget: Long?,
    val yesterdaySpent: Long,
    val settledPeriods: Int,
    val debtRepaymentMilestone: Boolean,
    val claimedKeys: Set<String>,
    val nowMs: Long = System.currentTimeMillis(),
) {
    val hasGoal get() = goals.isNotEmpty()
    fun activeDays(): Set<LocalDate> = recordedDays + contributionDays + reportViewedDays + budgetViewedDays
}

object Life {
    const val DAY_MS = 86_400_000L

    // ------------------------------------------------------------ Nhiệm vụ bổ sung của WIMM (TẠM THỜI)
    val WIMM_BUDGET = MissionDef("wimm_budget_keep", "daily", "Giữ ngân sách", "Chi tiêu hôm qua trong ngân sách ngày", 20, 0, false)
    val WIMM_SAVINGS = MissionDef("wimm_savings_step", "daily", "Bước tiết kiệm", "Góp vào một mục tiêu tiết kiệm", 30, 0, false)
    val WIMM_W_REPORT = MissionDef("wimm_weekly_report", "weekly", "Xem tổng kết tuần", "Xem Tổng kết ở chế độ Tuần", 50, 10, false)
    val WIMM_W_SAVINGS = MissionDef("wimm_weekly_savings", "weekly", "Tiến tới mục tiêu", "Góp vào mục tiêu ở 2 ngày trong tuần", 100, 20, false)

    // ------------------------------------------------------------ Nhiệm vụ mở khoá nhân vật (gói thiếu — TẠM THỜI)
    val UNLOCKS = listOf(
        MissionDef("unlock_mimi", "unlock", "Làm quen Mimi", "Ghi giao dịch vào 3 ngày khác nhau", 0, 0, false),
        MissionDef("unlock_bunbun", "unlock", "Làm quen Bunbun", "Góp vào mục tiêu tiết kiệm lần đầu", 0, 0, false),
        MissionDef("unlock_bobi", "unlock", "Làm quen Bobi", "Có thói quen tài chính vào 7 ngày khác nhau", 0, 0, false),
        MissionDef("unlock_pipi", "unlock", "Làm quen Pipi", "Hoàn tất một lần Quyết toán", 0, 0, false),
    )

    // ------------------------------------------------------------ Thành tựu (spec §6.4; gói chưa định nghĩa — TẠM THỜI)
    val ACHIEVEMENTS = listOf(
        AchievementDef("first_step", "First Step", "Ghi giao dịch đầu tiên", 10),
        AchievementDef("seven_day_hero", "7-Day Hero", "Ghi giao dịch vào 7 ngày khác nhau", 10),
        AchievementDef("budget_master", "Budget Master", "Hoàn thành rà soát ngân sách tháng", 10),
        AchievementDef("saving_star", "Saving Star", "Đạt 100% một mục tiêu tiết kiệm", 10),
        AchievementDef("financial_explorer", "Financial Explorer", "Xem tổng kết tài chính", 10),
        AchievementDef("debt_fighter", "Debt Fighter", "Trả được 50% một khoản bạn đang nợ", 10),
    )

    const val ONBOARDING_XP = 20
    val STREAK_MILESTONES = listOf(3 to 10, 7 to 20, 14 to 30, 30 to 50, 100 to 100)
    val STREAK_NAMES = mapOf(3 to "Thói quen mới", 7 to "Bền bỉ", 14 to "Kỷ luật", 30 to "Nhà vô địch tài chính", 100 to "Huyền thoại WIMM")

    /** Nền phòng (từ bản 3.0, không có trong gói). */
    val ROOMS = listOf(
        ShopItem("room_ivory", "Phòng ngà", 0), ShopItem("room_garden", "Vườn xanh", 30), ShopItem("room_sunset", "Hoàng hôn", 50),
        ShopItem("room_night", "Đêm sao", 80), ShopItem("room_gold", "Phòng champagne", 150),
    )

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    fun key(cadence: String, id: String, d: LocalDate) = when (cadence) {
        "daily" -> "daily:$id:$d"
        "weekly" -> "weekly:$id:${weekStart(d)}"
        "monthly" -> "monthly:$id:${YearMonth.from(d)}"
        "unlock" -> "unlock:$id"
        else -> "$cadence:$id"
    }

    // ------------------------------------------------------------ Cấp độ theo economy.json
    fun levelInfo(totalXp: Int, cat: Catalog): LevelInfo {
        val curve = cat.economy.xpToNext
        var level = 1
        var rest = totalXp.coerceAtLeast(0)
        while (level < cat.economy.maxLevel && level < curve.size && rest >= curve[level]) { rest -= curve[level]; level++ }
        val need = if (level < cat.economy.maxLevel && level < curve.size) curve[level] else 0
        return LevelInfo(level, rest, need, totalXp)
    }

    fun stage(c: CharacterDef, petLevel: Int): StageDef = c.stageFor(petLevel)

    // ------------------------------------------------------------ Chuỗi ngày (giờ địa phương, nghỉ 1 ngày/tuần)
    fun streak(activeDays: Set<LocalDate>, today: LocalDate): Int {
        if (activeDays.isEmpty()) return 0
        val earliest = activeDays.min()
        var cur = if (today in activeDays) today else today.minusDays(1)
        var count = 0
        val restUsed = HashSet<LocalDate>()
        while (!cur.isBefore(earliest)) {
            if (cur in activeDays) count++ else {
                val wk = weekStart(cur)
                if (count == 0 || wk in restUsed) break
                restUsed += wk
            }
            cur = cur.minusDays(1)
        }
        return count
    }

    // ------------------------------------------------------------ Đánh giá nhiệm vụ
    private fun st(def: MissionDef, key: String, claimed: Set<String>, done: Boolean, progress: Float, text: String, unlocks: String? = null) =
        MissionState(
            def, key,
            when { key in claimed -> MissionStatus.CLAIMED; done -> MissionStatus.COMPLETED; progress > 0f -> MissionStatus.IN_PROGRESS; else -> MissionStatus.AVAILABLE },
            if (done) 1f else progress.coerceIn(0f, 1f), text, unlocksCharacter = unlocks,
        )

    private fun locked(def: MissionDef, key: String, reason: String) = MissionState(def, key, MissionStatus.LOCKED, 0f, "", reason)

    /** Mục tiêu chỉ được tính cho mốc tiết kiệm nếu đã tạo ít nhất 1 ngày (chống tạo mục tiêu nhỏ để lấy thưởng). */
    private fun goalEligible(g: GoalFact, now: Long) = now - g.createdAt >= DAY_MS

    fun evaluate(f: MissionFacts, cat: Catalog): List<MissionState> {
        val d = f.today
        val c = f.claimedKeys
        val out = mutableListOf<MissionState>()
        val ws = weekStart(d)
        fun inWeek(days: Set<LocalDate>) = days.count { !it.isBefore(ws) && !it.isAfter(d) }
        val ym = YearMonth.from(d)
        val pack = cat.missions.associateBy { it.id }
        fun def(id: String, fallbackTitle: String, desc: String): MissionDef? = pack[id]?.let {
            MissionDef(it.id, it.cadence, it.title.get().ifBlank { fallbackTitle }, desc, it.xp, it.gem, true)
        }

        // --- Hằng ngày (gói)
        def("daily_record_one", "Ghi chép", "Ghi ít nhất 1 giao dịch hôm nay")?.let {
            out += st(it, key("daily", it.id, d), c, d in f.recordedDays, 0f, if (d in f.recordedDays) "Đã ghi" else "0/1")
        }
        def("daily_review_overview", "Kiểm tra", "Xem Tổng kết tài chính ít nhất 5 giây")?.let {
            out += st(it, key("daily", it.id, d), c, d in f.reportViewedDays, 0f, if (d in f.reportViewedDays) "Đã xem" else "Chưa xem")
        }
        // --- Hằng ngày (WIMM bổ sung)
        val y = d.minusDays(1)
        val bk = key("daily", WIMM_BUDGET.id, y)
        out += when {
            !f.hasBudgetNow -> locked(WIMM_BUDGET, bk, "Đặt ngân sách để mở")
            f.yesterdayDailyBudget == null -> locked(WIMM_BUDGET, bk, "Ngân sách có hiệu lực từ ngày mai")
            f.yesterdaySpent <= f.yesterdayDailyBudget -> st(WIMM_BUDGET, bk, c, true, 1f, "Hôm qua trong ngân sách")
            else -> MissionState(
                WIMM_BUDGET, bk, if (bk in c) MissionStatus.CLAIMED else MissionStatus.AVAILABLE, 0f,
                "Hôm qua chi nhiều hơn dự kiến. Không sao, hôm nay mình thử lại nhé",
            )
        }
        out += if (!f.hasGoal) locked(WIMM_SAVINGS, key("daily", WIMM_SAVINGS.id, d), "Tạo mục tiêu tiết kiệm để mở")
        else st(WIMM_SAVINGS, key("daily", WIMM_SAVINGS.id, d), c, d in f.contributionDays, 0f, if (d in f.contributionDays) "Đã góp" else "0/1")
        // --- Tiến bộ mỗi ngày (gói): đã NHẬN 3 nhiệm vụ ngày khác nhau
        def("daily_three_claimed", "Tiến bộ mỗi ngày", "Nhận thưởng 3 nhiệm vụ trong ngày")?.let { m ->
            val claimedToday = c.count { it.startsWith("daily:") && (it.endsWith(":$d") || it.endsWith(":$y") && it.startsWith("daily:${WIMM_BUDGET.id}:")) && !it.startsWith("daily:${m.id}:") }
            out += st(m, key("daily", m.id, d), c, claimedToday >= 3, claimedToday / 3f, "${minOf(claimedToday, 3)}/3")
        }

        // --- Hằng tuần
        def("weekly_track_five_days", "Thói quen bền bỉ", "Ghi giao dịch vào 5 ngày khác nhau trong tuần")?.let {
            val n = inWeek(f.recordedDays)
            out += st(it, key("weekly", it.id, d), c, n >= 5, n / 5f, "${minOf(n, 5)}/5 ngày")
        }
        inWeek(f.weekReportViewedDays).let { n ->
            out += st(WIMM_W_REPORT, key("weekly", WIMM_W_REPORT.id, d), c, n > 0, 0f, if (n > 0) "Đã xem" else "Chưa xem")
        }
        out += if (!f.hasGoal) locked(WIMM_W_SAVINGS, key("weekly", WIMM_W_SAVINGS.id, d), "Tạo mục tiêu tiết kiệm để mở")
        else inWeek(f.contributionDays).let { n -> st(WIMM_W_SAVINGS, key("weekly", WIMM_W_SAVINGS.id, d), c, n >= 2, n / 2f, "${minOf(n, 2)}/2 ngày") }

        // --- Hằng tháng
        def("monthly_budget_review", "Nhà hoạch định ngân sách", "Rà soát ngân sách trong tháng (mở màn Ngân sách ≥5 giây)")?.let {
            val k = key("monthly", it.id, d)
            out += if (!f.hasBudgetNow && k !in c) locked(it, k, "Đặt ngân sách để mở")
            else st(it, k, c, f.budgetViewedDays.any { day -> YearMonth.from(day) == ym }, 0f, "Tháng ${ym.monthValue}")
        }

        // --- Cột mốc tiết kiệm (mỗi mục tiêu một lần)
        def("savings_milestone_25", "Chạm mốc 25%", "Một mục tiêu tiết kiệm đạt 25%")?.let { m ->
            val pct = (pack[m.id]?.value ?: 25).coerceAtLeast(1)
            if (f.goals.isEmpty()) out += locked(m, "milestone:${m.id}", "Tạo mục tiêu tiết kiệm để mở")
            f.goals.forEach { g ->
                val k = "milestone:${m.id}:goal:${g.id}"
                val frac = if (g.target <= 0) 0f else g.saved.toFloat() / g.target
                val reached = frac * 100 >= pct
                out += if (reached && !goalEligible(g, f.nowMs) && k !in c)
                    MissionState(m, k, MissionStatus.IN_PROGRESS, 0.99f, "Mục tiêu mới tạo — nhận được sau 24 giờ")
                else st(m, k, c, reached, frac * 100 / pct, "${(frac * 100).toInt()}% / $pct%")
            }
        }

        // --- Mở khoá nhân vật
        val activeCount = f.activeDays().size
        val unlockFacts = mapOf(
            "unlock_mimi" to (f.recordedDays.size to 3),
            "unlock_bunbun" to (f.contributionDays.size.coerceAtMost(1) to 1),
            "unlock_bobi" to (activeCount to 7),
            "unlock_pipi" to (f.settledPeriods.coerceAtMost(1) to 1),
        )
        for (u in UNLOCKS) {
            val ch = cat.characters.firstOrNull { (it.unlock as? Unlock.MissionClaimed)?.missionId == u.id } ?: continue
            val (have, need) = unlockFacts.getValue(u.id)
            out += st(u, key("unlock", u.id, d), c, have >= need, have.toFloat() / need, "${minOf(have, need)}/$need", unlocks = ch.id)
        }
        return out
    }

    /** Thành tựu đạt được dựa trên dữ liệu thật (tự trao, mỗi thành tựu một lần). */
    fun achievementsMet(f: MissionFacts): Set<String> = buildSet {
        if (f.recordedDays.isNotEmpty()) add("first_step")
        if (f.recordedDays.size >= 7) add("seven_day_hero")
        if (f.claimedKeys.any { it.startsWith("monthly:monthly_budget_review:") }) add("budget_master")
        if (f.goals.any { it.target > 0 && it.saved >= it.target && goalEligible(it, f.nowMs) }) add("saving_star")
        if (f.reportViewedDays.isNotEmpty()) add("financial_explorer")
        if (f.debtRepaymentMilestone) add("debt_fighter")
    }

    /** Nhân vật đã mở khoá theo điều kiện trong characters.json. */
    fun unlocked(c: CharacterDef, playerLevel: Int, claimed: Set<String>, achievementCount: Int): Boolean = when (val u = c.unlock) {
        Unlock.Starter -> true
        is Unlock.MissionClaimed -> "unlock:${u.missionId}" in claimed
        is Unlock.PlayerLevel -> playerLevel >= u.level
        is Unlock.AchievementCount -> achievementCount >= u.count
        is Unlock.Unknown -> false
    }

    fun unlockText(c: CharacterDef): String = when (val u = c.unlock) {
        Unlock.Starter -> "Bạn đồng hành khởi đầu"
        is Unlock.MissionClaimed -> UNLOCKS.firstOrNull { it.id == u.missionId }?.let { "Nhiệm vụ: ${it.description}" } ?: "Nhiệm vụ ${u.missionId}"
        is Unlock.PlayerLevel -> "Đạt cấp người chơi ${u.level}"
        is Unlock.AchievementCount -> "Đạt ${u.count} thành tựu"
        is Unlock.Unknown -> "Điều kiện đang cập nhật"
    }
}

// ================================================================ Lưu trữ (trên Repository)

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

suspend fun Repository.missionFacts(today: LocalDate = LocalDate.now(zone()), now: Long = System.currentTimeMillis()): MissionFacts = io {
    val y = today.minusDays(1)
    MissionFacts(
        today = today,
        recordedDays = eventDays(GameEvent.TX_CREATED, "tx"),
        contributionDays = eventDays(GameEvent.GOAL_CONTRIB, "contrib"),
        reportViewedDays = eventDays(GameEvent.REPORT_VIEWED) + eventDays(GameEvent.REPORT_WEEK_VIEWED),
        weekReportViewedDays = eventDays(GameEvent.REPORT_WEEK_VIEWED),
        budgetViewedDays = eventDays(GameEvent.BUDGET_VIEWED),
        goals = db.rawQuery(
            "SELECT g.id, g.created_at, g.target, COALESCE((SELECT SUM(amount) FROM goal_contributions c WHERE c.goal_id=g.id),0) FROM goals g", null
        ).use { c -> buildList { while (c.moveToNext()) add(GoalFact(c.getLong(0), c.getLong(1), c.getLong(3), c.getLong(2))) } },
        hasBudgetNow = budgetAt(Long.MAX_VALUE) != null,
        yesterdayDailyBudget = budgetAt(y.startMs())?.let { dailyBudget(it, y) },
        yesterdaySpent = spentBetween(y.startMs(), y.endMs()),
        settledPeriods = db.rawQuery("SELECT COUNT(*) FROM periods WHERE end_at IS NOT NULL", null).use { it.moveToFirst(); it.getInt(0) },
        debtRepaymentMilestone = db.rawQuery(
            """SELECT 1 FROM debts d WHERE d.direction='I_OWE' AND
               (SELECT COALESCE(SUM(amount),0) FROM debt_payments p WHERE p.debt_id=d.id) * 2 >= d.amount
               AND EXISTS(SELECT 1 FROM debt_payments p WHERE p.debt_id=d.id) LIMIT 1""", null
        ).use { it.moveToFirst() },
        claimedKeys = claimedKeysSync(),
        nowMs = now,
    )
}

// ------------------------------------------------------------ Ví, sổ cái, cấp độ

suspend fun Repository.wallet(): GameWallet = io {
    db.rawQuery("SELECT COALESCE(SUM(xp),0), COALESCE(SUM(gems),0) FROM reward_ledger", null).use { it.moveToFirst(); GameWallet(it.getInt(0), it.getInt(1)) }
}

suspend fun Repository.ledger(): List<LedgerEntry> = io {
    db.rawQuery("SELECT * FROM reward_ledger ORDER BY at DESC, id DESC", null).use { c ->
        buildList {
            while (c.moveToNext()) add(
                LedgerEntry(
                    c.getString(c.getColumnIndexOrThrow("reward_key")), c.getInt(c.getColumnIndexOrThrow("xp")),
                    c.getInt(c.getColumnIndexOrThrow("gems")), c.getString(c.getColumnIndexOrThrow("reason")), c.getLong(c.getColumnIndexOrThrow("at")),
                )
            )
        }
    }
}

private fun Repository.dayTotalsSync(day: LocalDate): Pair<Int, Int> =
    db.rawQuery(
        "SELECT COALESCE(SUM(CASE WHEN xp>0 THEN xp ELSE 0 END),0), COALESCE(SUM(CASE WHEN gems>0 THEN gems ELSE 0 END),0) FROM reward_ledger WHERE at>=? AND at<?",
        arrayOf(day.startMs().toString(), day.endMs().toString())
    ).use { it.moveToFirst(); it.getInt(0) to it.getInt(1) }

/**
 * Ghi phần thưởng idempotent (khoá duy nhất). Áp trần mềm mỗi ngày từ economy.json khi [cap] != null.
 * XP được ghi cho thú đang đồng hành ([petId]). Trả về (đã ghi?, bị giới hạn?).
 */
internal fun Repository.grantSync(key: String, xp: Int, gems: Int, reason: String, at: Long, petId: String? = null, cap: Pair<Int, Int>? = null): Pair<Boolean, Boolean> {
    var x = xp; var g = gems; var capped = false
    if (cap != null) {
        val (ux, ug) = dayTotalsSync(at.toLocalDate())
        if (x > 0) x = minOf(x, (cap.first - ux).coerceAtLeast(0)).also { if (it < xp) capped = true }
        if (g > 0) g = minOf(g, (cap.second - ug).coerceAtLeast(0)).also { if (it < gems) capped = true }
    }
    return try {
        db.insertOrThrow("reward_ledger", null, ContentValues().apply {
            put("reward_key", key); put("xp", x); put("gems", g)
            put("reason", if (capped) "$reason (đạt giới hạn ngày)" else reason); put("at", at)
            if (petId == null) putNull("pet_id") else put("pet_id", petId)
        })
        true to capped
    } catch (_: SQLiteConstraintException) {
        false to false
    }
}

suspend fun Repository.grant(key: String, xp: Int, gems: Int, reason: String, at: Long = System.currentTimeMillis(), petId: String? = null): Boolean =
    io { grantSync(key, xp, gems, reason, at, petId).first }

private fun Repository.totalXpSync() = db.rawQuery("SELECT COALESCE(SUM(xp),0) FROM reward_ledger", null).use { it.moveToFirst(); it.getInt(0) }

/** XP của từng thú = XP nhận được khi thú đó đang đồng hành × xp_multiplier. Dữ liệu cũ (chưa có pet_id) thuộc thú mặc định. */
private fun Repository.petXpSync(c: CharacterDef, defaultId: String): Int =
    db.rawQuery(
        "SELECT COALESCE(SUM(xp),0) FROM reward_ledger WHERE xp>0 AND COALESCE(pet_id, ?)=?", arrayOf(defaultId, c.id)
    ).use { it.moveToFirst(); (it.getInt(0) * c.xpMultiplier).toInt() }

suspend fun Repository.petXp(c: CharacterDef, cat: Catalog): Int = io { petXpSync(c, cat.defaultCharacterId) }

/**
 * Nhận thưởng: kiểm tra lại điều kiện bằng dữ liệu thật ngay lúc nhận (không tin nút bấm),
 * ghi sổ cái trong một transaction. Không thể nhận trùng.
 */
suspend fun Repository.claim(key: String, cat: Catalog, today: LocalDate = LocalDate.now(zone())): ClaimResult {
    val f = missionFacts(today)
    val m = Life.evaluate(f, cat).firstOrNull { it.key == key } ?: return ClaimResult(false)
    val pet = cat.character(profile("active_pet") ?: cat.defaultCharacterId)
    return io {
        if (m.status != MissionStatus.COMPLETED) return@io ClaimResult(false)
        val pBefore = Life.levelInfo(totalXpSync(), cat).level
        val petBefore = Life.levelInfo(petXpSync(pet, cat.defaultCharacterId), cat).level
        db.beginTransaction()
        try {
            val (ok, capped) = grantSync(
                m.key, m.def.xp, m.def.gems, m.def.title, System.currentTimeMillis(), pet.id,
                cap = cat.economy.dailyXpCap to cat.economy.dailyGemCap,
            )
            db.setTransactionSuccessful()
            val petAfter = Life.levelInfo(petXpSync(pet, cat.defaultCharacterId), cat).level
            ClaimResult(
                ok, pBefore, Life.levelInfo(totalXpSync(), cat).level, petBefore, petAfter,
                pet.stageFor(petBefore).id, pet.stageFor(petAfter).id, capped,
                unlockedCharacter = if (ok) m.unlocksCharacter else null,
            )
        } finally {
            db.endTransaction()
        }
    }
}

/** Trao mốc chuỗi ngày và thành tựu đã đạt (tự động, mỗi thứ một lần). Trả về tên những gì vừa đạt. */
suspend fun Repository.grantAutomatic(f: MissionFacts, streak: Int, cat: Catalog): List<String> {
    val pet = profile("active_pet") ?: cat.defaultCharacterId
    return io {
        val cap = cat.economy.dailyXpCap to cat.economy.dailyGemCap
        val now = System.currentTimeMillis()
        val got = mutableListOf<String>()
        Life.STREAK_MILESTONES.filter { streak >= it.first }.forEach { (days, gems) ->
            if (grantSync("streak:$days", 0, gems, "Chuỗi $days ngày · ${Life.STREAK_NAMES[days]}", now, pet, cap).first) got += "Chuỗi $days ngày"
        }
        val met = Life.achievementsMet(f)
        Life.ACHIEVEMENTS.filter { it.id in met }.forEach { a ->
            if (grantSync("achievement:${a.id}", 0, a.gems, "Thành tựu: ${a.title}", now, pet, cap).first) got += "Thành tựu ${a.title}"
        }
        got
    }
}

suspend fun Repository.achievements(): List<AchievementState> = io {
    val earned = db.rawQuery("SELECT reward_key, at FROM reward_ledger WHERE reward_key LIKE 'achievement:%'", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0).removePrefix("achievement:"), c.getLong(1)) }
    }
    Life.ACHIEVEMENTS.map { AchievementState(it, earned[it.id]) }
}

// ------------------------------------------------------------ Hồ sơ, thú đồng hành

suspend fun Repository.profile(k: String): String? = io {
    db.rawQuery("SELECT v FROM game_profile WHERE k=?", arrayOf(k)).use { if (it.moveToFirst()) it.getString(0) else null }
}

suspend fun Repository.setProfile(k: String, v: String) = io {
    db.insertWithOnConflict("game_profile", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
}

/** Chọn thú đồng hành (chỉ khi đã mở khoá). */
suspend fun Repository.selectPet(c: CharacterDef, cat: Catalog): Boolean {
    val claimed = io { claimedKeysSync() }
    val level = Life.levelInfo(wallet().xp, cat).level
    val ach = achievements().count { it.earnedAt != null }
    if (!Life.unlocked(c, level, claimed, ach)) return false
    setProfile("active_pet", c.id)
    ensureDefaultEquipment(c)
    return true
}

// ------------------------------------------------------------ Túi đồ & trang bị (items.json)

/** Vật phẩm sở hữu: đã mua bằng Gem, hoặc miễn phí và đủ cấp người chơi. */
suspend fun Repository.ownedCatalogItems(cat: Catalog): Set<String> {
    val level = Life.levelInfo(wallet().xp, cat).level
    return io {
        val bought = db.rawQuery("SELECT reward_key FROM reward_ledger WHERE reward_key LIKE 'item:%'", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0).removePrefix("item:")) }
        }
        cat.items.filter { it.id in bought || (it.price == 0 && level >= it.unlockLevel) }.map { it.id }.toSet()
    }
}

/** Mua vật phẩm trong items.json bằng Gem. Trả về lỗi hoặc null nếu thành công. */
suspend fun Repository.buyItem(item: ItemDef, cat: Catalog): String? {
    val level = Life.levelInfo(wallet().xp, cat).level
    if (level < item.unlockLevel) return "Cần đạt cấp ${item.unlockLevel}"
    if (item.price <= 0) return null
    return io {
        db.beginTransaction()
        try {
            val owned = db.rawQuery("SELECT 1 FROM reward_ledger WHERE reward_key=?", arrayOf("item:${item.id}")).use { it.moveToFirst() }
            val gems = db.rawQuery("SELECT COALESCE(SUM(gems),0) FROM reward_ledger", null).use { it.moveToFirst(); it.getInt(0) }
            when {
                owned -> "Bạn đã có vật phẩm này"
                gems < item.price -> "Chưa đủ Gem"
                !grantSync("item:${item.id}", 0, -item.price, "Mua ${item.id}", System.currentTimeMillis()).first -> "Bạn đã có vật phẩm này"
                else -> null
            }.also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }
}

suspend fun Repository.equipment(petId: String): Map<String, String> = io {
    db.rawQuery("SELECT slot, item_id FROM pet_equipment WHERE pet_id=?", arrayOf(petId)).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }
}

/** Trang bị mặc định của nhân vật (default_equipment) được mặc sẵn lần đầu. */
suspend fun Repository.ensureDefaultEquipment(c: CharacterDef, cat: Catalog? = null) {
    if (profile("equip_init:${c.id}") != null) return
    io {
        c.defaultEquipment.forEach { id ->
            val slot = cat?.item(id)?.slot ?: "neck"
            db.insertWithOnConflict("pet_equipment", null, ContentValues().apply {
                put("pet_id", c.id); put("slot", slot); put("item_id", id)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }
    setProfile("equip_init:${c.id}", "1")
}

/** Mặc vật phẩm vào ô tương ứng (thay đồ cũ trong cùng ô). */
suspend fun Repository.equip(c: CharacterDef, item: ItemDef, cat: Catalog): String? {
    if (!item.wearable) return "Vật phẩm này không mặc được"
    if (item.slot !in c.supportedSlots) return "${c.name.get()} không mặc được ở vị trí này"
    if (item.id !in ownedCatalogItems(cat)) return "Bạn chưa có vật phẩm này"
    io {
        db.delete("pet_equipment", "pet_id=? AND item_id=?", arrayOf(c.id, item.id))
        db.insertWithOnConflict("pet_equipment", null, ContentValues().apply {
            put("pet_id", c.id); put("slot", item.slot); put("item_id", item.id)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    return null
}

suspend fun Repository.unequip(petId: String, itemId: String) = io {
    db.delete("pet_equipment", "pet_id=? AND item_id=?", arrayOf(petId, itemId))
}

suspend fun Repository.roomItems(): Set<String> = io {
    db.rawQuery("SELECT item_id FROM room_items", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
}

suspend fun Repository.setPlaced(itemId: String, placed: Boolean) = io {
    if (placed) db.insertWithOnConflict("room_items", null, ContentValues().apply { put("item_id", itemId); put("placed_at", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE)
    else db.delete("room_items", "item_id=?", arrayOf(itemId))
}

// ------------------------------------------------------------ Nền phòng (WIMM)

suspend fun Repository.ownedRooms(): Set<String> = io {
    db.rawQuery("SELECT reward_key FROM reward_ledger WHERE reward_key LIKE 'shop:%'", null).use { c ->
        buildSet { add("room_ivory"); while (c.moveToNext()) add(c.getString(0).removePrefix("shop:")) }
    }
}

suspend fun Repository.buyRoom(item: ShopItem): String? = io {
    db.beginTransaction()
    try {
        val owned = db.rawQuery("SELECT 1 FROM reward_ledger WHERE reward_key=?", arrayOf("shop:${item.id}")).use { it.moveToFirst() }
        val gems = db.rawQuery("SELECT COALESCE(SUM(gems),0) FROM reward_ledger", null).use { it.moveToFirst(); it.getInt(0) }
        when {
            item.price <= 0 -> null
            owned -> "Bạn đã có vật phẩm này"
            gems < item.price -> "Chưa đủ Gem"
            !grantSync("shop:${item.id}", 0, -item.price, "Mua ${item.name}", System.currentTimeMillis()).first -> "Bạn đã có vật phẩm này"
            else -> null
        }.also { db.setTransactionSuccessful() }
    } finally {
        db.endTransaction()
    }
}

/** Xoá toàn bộ dữ liệu game. Dữ liệu tài chính giữ nguyên. */
suspend fun Repository.resetGame() = io {
    for (t in listOf("game_events", "reward_ledger", "game_profile", "pet_equipment", "room_items")) db.delete(t, null, null)
}
