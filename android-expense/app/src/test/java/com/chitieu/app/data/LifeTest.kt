package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LifeTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val repo = Repository(ctx)
    private val today = LocalDate.now(zone())

    @Before fun enable() = AppSettings.updateLifeEnabled(true)

    private suspend fun record(amount: Long = 100_00, type: TxType = TxType.EXPENSE, at: Long = System.currentTimeMillis()) =
        repo.save(Transaction(periodId = repo.currentPeriod().id, type = type, amount = amount, note = "x", createdAt = at))

    private suspend fun status(code: String) = repo.missionFacts(today).let { f ->
        (Life.evaluateDaily(f) + Life.evaluateWeekly(f)).first { it.def.code == code }.status
    }

    @Test fun levelTable() {
        assertEquals(1, Life.levelInfo(0).level)
        assertEquals(2, Life.levelInfo(100).level)
        assertEquals(25, Life.levelInfo(125).xpIntoLevel)
        assertEquals(3, Life.levelInfo(225).level)
        assertEquals("Young", Life.levelInfo((1..5).sumOf { Life.xpForLevel(it) }).stage)
    }

    @Test fun recordMissionIsIdempotentAndValidated() = runBlocking {
        assertEquals(MissionStatus.AVAILABLE, status("RECORD"))
        // Không thể nhận khi chưa hoàn thành (chỉ bấm nút không đủ)
        assertFalse(repo.claim("RECORD", today).granted)
        record()
        record() // tách nhiều giao dịch không cho thêm XP
        assertEquals(MissionStatus.COMPLETED, status("RECORD"))
        assertTrue(repo.claim("RECORD", today).granted)
        assertFalse(repo.claim("RECORD", today).granted) // nhận lần 2 bị chặn
        assertEquals(10, repo.wallet().xp)
        assertEquals(MissionStatus.CLAIMED, status("RECORD"))
    }

    @Test fun deletedTransactionNoLongerCounts() = runBlocking {
        val id = record()
        assertEquals(MissionStatus.COMPLETED, status("RECORD"))
        repo.delete(repo.transaction(id)!!)
        assertEquals(MissionStatus.AVAILABLE, status("RECORD"))
    }

    @Test fun backdatedAndAutoAddedTransactionsDoNotCountAsRecordingToday() = runBlocking {
        // Ngày ghi trên giao dịch không quan trọng: tính theo thời điểm người dùng tạo
        record(at = today.minusDays(10).startMs())
        assertEquals(MissionStatus.COMPLETED, status("RECORD"))
        // Giao dịch tự thêm từ thông báo / từ sổ nợ không phải người dùng tự ghi -> không tính
        repo.resetGame()
        repo.saveDebt(Debt(direction = DebtDirection.I_OWE, person = "A", amount = 1_000_00, note = "", createdAt = 1, dueAt = null), recordTransaction = true)
        assertEquals(MissionStatus.AVAILABLE, status("RECORD"))
    }

    @Test fun nothingIsRecordedWhenLifeDisabled() = runBlocking {
        AppSettings.updateLifeEnabled(false)
        record()
        AppSettings.updateLifeEnabled(true)
        assertEquals(MissionStatus.AVAILABLE, status("RECORD"))
    }

    @Test fun budgetMissionUsesBudgetEffectiveBeforeTheDay() = runBlocking {
        assertEquals(MissionStatus.LOCKED, status("BUDGET"))
        val y = today.minusDays(1)
        // Ngân sách đặt hôm nay chưa áp dụng cho hôm qua (chống đặt ngân sách lớn để qua nhiệm vụ)
        repo.setBudget(31_000_00, now = System.currentTimeMillis())
        assertEquals(MissionStatus.LOCKED, status("BUDGET"))
        repo.resetGame()
        repo.db.delete("budgets", null, null)
        repo.setBudget(3_100_000_00, now = y.minusDays(5).startMs())
        record(at = y.startMs() + 3_600_000) // chi hôm qua, nhỏ hơn ngân sách ngày
        assertEquals(MissionStatus.COMPLETED, status("BUDGET"))
        assertTrue(repo.claim("BUDGET", today).granted)
    }

    @Test fun savingsAndDailySet() = runBlocking {
        assertEquals(MissionStatus.LOCKED, status("SAVINGS"))
        assertEquals(MissionStatus.LOCKED, status("DAILY_SET"))
        val g = repo.saveGoal(Goal(name = "Quỹ dự phòng", target = 100_000_00, createdAt = 1, deadline = null))
        repo.contribute(g, 5_000_00)
        record()
        repo.recordEvent(GameEvent.REPORT_VIEWED)
        assertEquals(MissionStatus.COMPLETED, status("SAVINGS"))
        assertEquals(MissionStatus.COMPLETED, status("DAILY_SET"))
        // Góp không tạo giao dịch -> Thu/Chi không đổi ngoài khoản đã ghi
        assertEquals(100_00L, repo.summary(repo.currentPeriod()).expense)
        assertEquals(5_000_00L, repo.goals().single().saved)
        assertTrue(repo.claim("DAILY_SET", today).granted)
        assertEquals(10, repo.wallet().gems)
    }

    @Test fun streakWithRestDay() {
        val d = LocalDate.of(2026, 12, 17) // thứ Năm
        assertEquals(0, Life.streak(emptySet(), d))
        val days = setOf(d.minusDays(1), d.minusDays(2), d.minusDays(4), d.minusDays(5))
        // Hôm nay chưa hoạt động không làm đứt chuỗi; 15/12 bỏ lỡ dùng ngày nghỉ của tuần
        assertEquals(4, Life.streak(days, d))
        // Bỏ lỡ 2 ngày trong cùng một tuần -> chuỗi dừng
        assertEquals(1, Life.streak(setOf(d, d.minusDays(3)), d))
    }

    @Test fun shopAndResetKeepFinance() = runBlocking {
        record()
        repo.grant("test:gems", 0, 40, "test")
        assertEquals("Chưa đủ Gem", repo.buy(Life.SHOP.first { it.id == "room_sunset" }))
        assertEquals(null, repo.buy(Life.SHOP.first { it.id == "room_garden" }))
        assertEquals("Bạn đã có vật phẩm này", repo.buy(Life.SHOP.first { it.id == "room_garden" }))
        assertEquals(10, repo.wallet().gems)
        assertTrue("room_garden" in repo.ownedItems())
        val before = repo.summary(repo.currentPeriod())
        repo.resetGame()
        assertEquals(Wallet(0, 0), repo.wallet())
        assertEquals(before, repo.summary(repo.currentPeriod()))
    }

    @Test fun streakMilestonesGrantOnce() = runBlocking {
        assertEquals(listOf(3), repo.grantStreakMilestones(3))
        assertEquals(emptyList<Int>(), repo.grantStreakMilestones(3))
        assertEquals(listOf(7), repo.grantStreakMilestones(8))
        assertEquals(30, repo.wallet().gems)
    }
}
