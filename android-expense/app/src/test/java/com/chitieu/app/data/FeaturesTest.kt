package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.ui.ReportBuilder
import com.chitieu.app.ui.ReportKind
import com.chitieu.app.ui.ReportRange
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeaturesTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Các khẳng định dùng chuỗi gốc tiếng Việt (Robolectric mặc định en-US). */
    @Before fun vietnamese() = com.chitieu.app.I18n.apply(ctx, "vi")
    private val repo = Repository(ctx)
    private val day = 86_400_000L

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis

    private suspend fun tx(type: TxType, amount: Long, note: String, time: Long) =
        repo.save(Transaction(periodId = repo.currentPeriod().id, type = type, amount = amount, note = note, createdAt = time))

    @Test
    fun weekAndMonthRanges() {
        // 16/12/2026 là thứ Tư -> tuần từ thứ Hai 14/12 đến hết Chủ nhật 20/12
        val w = ReportRange.ofTime(ReportKind.WEEK, at(2026, 12, 16))
        assertEquals(at(2026, 12, 14, 0), w.start)
        assertEquals(at(2026, 12, 21, 0), w.end)
        assertEquals(at(2026, 12, 7, 0), w.shift(-1).start)
        val m = ReportRange.ofTime(ReportKind.MONTH, at(2026, 12, 16))
        assertEquals(at(2026, 12, 1, 0), m.start)
        assertEquals(at(2027, 1, 1, 0), m.end)
        assertEquals(at(2026, 11, 1, 0), m.shift(-1).start)
    }

    @Test
    fun weeklyReport() = runBlocking {
        // Tuần trước
        tx(TxType.INCOME, 50_000_00, "Зарплата", at(2026, 12, 8))
        tx(TxType.EXPENSE, 2_000_00, "Пятёрочка", at(2026, 12, 9))
        tx(TxType.EXPENSE, 1_000_00, "Метро", at(2026, 12, 10))
        // Tuần này
        tx(TxType.INCOME, 10_000_00, "Аванс", at(2026, 12, 15))
        tx(TxType.EXPENSE, 5_000_00, "Пятёрочка", at(2026, 12, 15))
        tx(TxType.EXPENSE, 800_00, "Метро", at(2026, 12, 16))
        tx(TxType.EXPENSE, 12_000_00, "Mua điện thoại", at(2026, 12, 17))

        val r = ReportBuilder.load(repo, ReportRange.ofTime(ReportKind.WEEK, at(2026, 12, 16)))
        assertEquals(10_000_00L, r.income)
        assertEquals(17_800_00L, r.expense)
        assertEquals(50_000_00L, r.prevIncome)
        assertEquals("Mua sắm", r.byCategory.first().category.label)
        assertEquals(12_000_00L, r.largest!!.amount)
        // Đi chợ tăng 3.000, Mua sắm mới xuất hiện (+12.000) -> Mua sắm đứng đầu; Đi lại giảm nên không có
        assertEquals(listOf("Mua sắm", "Đi chợ"), r.risers.map { it.category.label })
        assertEquals(50_000_00L - 3_000_00 + 10_000_00 - 17_800_00, r.netWorth)
    }

    @Test
    fun debtsWithPaymentsAndTransactions() = runBlocking {
        val id = repo.saveDebt(
            Debt(direction = DebtDirection.OWED_TO_ME, person = "Иван", amount = 10_000_00, note = "", createdAt = 1, dueAt = 2),
            recordTransaction = true,
        )
        var d = repo.debt(id)!!
        assertTrue(d.overdue(now = 10))
        assertEquals(10_000_00L, repo.summary(repo.currentPeriod()).expense) // cho mượn = chi
        repo.addPayment(d, 4_000_00, 5, "", recordTransaction = true)
        d = repo.debt(id)!!
        assertEquals(6_000_00L, d.remaining)
        assertEquals(4_000_00L, repo.summary(repo.currentPeriod()).income) // được trả = thu
        repo.addPayment(d, 6_000_00, 6, "hết", recordTransaction = false)
        d = repo.debt(id)!!
        assertTrue(d.settled)
        assertFalse(d.overdue(now = 10))
        assertEquals(2, repo.payments(id).size)

        repo.saveDebt(Debt(direction = DebtDirection.I_OWE, person = "Мама", amount = 3_000_00, note = "", createdAt = 1, dueAt = null))
        assertEquals(2, repo.debts().size)
        repo.deleteDebt(id)
        assertEquals(1, repo.debts().size)
        assertNull(repo.debt(id))
    }

    @Test
    fun healthScore() {
        val perfect = FinancialHealth.compute(
            FinancialHealth.Inputs(100_000, 60_000, 60_000, 0, 0, 500_000, true)
        )
        assertEquals(100, perfect.total)
        assertEquals("Rất tốt", perfect.grade)

        val poor = FinancialHealth.compute(
            FinancialHealth.Inputs(100_000, 120_000, 70_000, 400_000, 1, -10_000, true)
        )
        // tiết kiệm âm 0, chi tăng 71% -> 0, nợ 4 tháng thu nhập -> 0 (đã trừ quá hạn), không quỹ -> 0
        assertEquals(0, poor.total)
        assertEquals("Cần cải thiện", poor.grade)

        val mid = FinancialHealth.compute(
            FinancialHealth.Inputs(100_000, 90_000, null, 0, 0, 90_000, true)
        )
        // tiết kiệm 10% -> 18, chưa có lịch sử -> 14, không nợ -> 25, quỹ 1 tháng -> 7
        assertEquals(18 + 14 + 25 + 7, mid.total)

        assertFalse(FinancialHealth.compute(FinancialHealth.Inputs(0, 0, null, 0, 0, 0, false)).hasData)
    }

    @Test
    fun healthLoadsFromRepository() = runBlocking {
        val now = System.currentTimeMillis()
        tx(TxType.INCOME, 100_000_00, "Зарплата", now - 2 * day)
        tx(TxType.EXPENSE, 50_000_00, "Квартира", now - day)
        val s = FinancialHealth.load(repo, now)
        assertTrue(s.hasData)
        assertEquals(35, s.parts[0].points) // để dành 50%
        assertEquals(25, s.parts[2].points) // không nợ
    }
}
