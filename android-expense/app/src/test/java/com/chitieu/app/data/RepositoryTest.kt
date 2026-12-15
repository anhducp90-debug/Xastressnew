package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.ui.groupDigits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepositoryTest {
    private val repo = Repository(ApplicationProvider.getApplicationContext())

    private suspend fun add(type: TxType, amount: Long, note: String = "") {
        repo.save(Transaction(periodId = repo.currentPeriod().id, type = type, amount = amount, note = note, createdAt = System.currentTimeMillis()))
    }

    @Test
    fun dashboardTotals() = runBlocking {
        add(TxType.INCOME, 10_000_000, "Lương")
        add(TxType.INCOME, 500_000, "Thưởng")
        add(TxType.EXPENSE, 2_000_000, "Tiền nhà")
        val s = repo.summary(repo.currentPeriod())
        assertEquals(10_500_000, s.income)
        assertEquals(2_000_000, s.expense)
        assertEquals(8_500_000, s.balance)
        assertEquals(3, repo.transactions(s.period.id).size)
    }

    @Test
    fun settleCarryDebtToNextPeriod() = runBlocking {
        add(TxType.INCOME, 1_000_000)
        add(TxType.EXPENSE, 1_300_000)
        val first = repo.currentPeriod()
        val result = repo.settle(carryOver = true)
        assertEquals(-300_000, result.balance)

        val next = repo.currentPeriod()
        assertTrue(next.id != first.id)
        assertEquals(-300_000, next.carryIn)
        assertTrue(repo.transactions(next.id).isEmpty())

        add(TxType.INCOME, 500_000)
        assertEquals(200_000, repo.summary(repo.currentPeriod()).balance)

        val closed = repo.closedPeriods().single()
        assertEquals(first.id, closed.id)
        assertEquals(1_000_000, closed.totalIncome)
        assertEquals(1_300_000, closed.totalExpense)
        assertEquals(-300_000, closed.balance)
        assertTrue(closed.carriedOver)
    }

    @Test
    fun settleWithoutCarryStartsFromZero() = runBlocking {
        add(TxType.INCOME, 2_000_000)
        add(TxType.EXPENSE, 500_000)
        repo.settle(carryOver = false)
        val next = repo.currentPeriod()
        assertEquals(0, next.carryIn)
        assertEquals(0, repo.summary(next).balance)
        assertFalse(repo.closedPeriods().single().carriedOver)
        assertNull(next.endAt)
    }

    @Test
    fun upgradeFromVersion1KeepsAmounts() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Tạo DB theo định dạng bản 1.0 (số tiền lưu nguyên đồng)
        val path = ctx.getDatabasePath("chitieu.db").apply { parentFile?.mkdirs(); delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL("CREATE TABLE periods(id INTEGER PRIMARY KEY AUTOINCREMENT, start_at INTEGER NOT NULL, end_at INTEGER, carry_in INTEGER NOT NULL DEFAULT 0, total_income INTEGER NOT NULL DEFAULT 0, total_expense INTEGER NOT NULL DEFAULT 0, balance INTEGER NOT NULL DEFAULT 0, carried_over INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE transactions(id INTEGER PRIMARY KEY AUTOINCREMENT, period_id INTEGER NOT NULL, type TEXT NOT NULL, amount INTEGER NOT NULL, note TEXT NOT NULL, created_at INTEGER NOT NULL, image_path TEXT)")
            db.execSQL("INSERT INTO periods(start_at, end_at, carry_in, total_income, total_expense, balance, carried_over) VALUES (1, 2, 0, 1000, 1300, -300, 1)")
            db.execSQL("INSERT INTO periods(start_at, carry_in) VALUES (2, -300)")
            db.execSQL("INSERT INTO transactions(period_id, type, amount, note, created_at) VALUES (2, 'INCOME', 500000, 'Lương', 3)")
            db.version = 1
        }
        val r = Repository(ctx)
        val s = r.summary(r.currentPeriod())
        assertEquals(500000_00L, s.income)
        assertEquals(-300_00L, s.period.carryIn)
        assertEquals(-300_00L, r.closedPeriods().single().balance)
        assertTrue(r.pendings().isEmpty())
    }

    @Test
    fun formatting() {
        assertEquals("1.234.567", groupDigits(1_234_567))
        assertEquals("-300.000", groupDigits(-300_000))
        assertEquals("0", groupDigits(0))
    }

    @Test
    fun notificationPendingFlow() = runBlocking {
        val parsed = NotificationParser.parse("MoMo", "Bạn vừa nhận 200.000đ từ A. Lời nhắn: tra tien")!!
        assertTrue(repo.ingest("vn.momo", "MoMo", parsed, "raw", 1000L, autoAdd = false))
        assertFalse("trùng thông báo", repo.ingest("vn.momo", "MoMo", parsed, "raw", 2000L, autoAdd = false))
        val p = repo.pendings().single()
        repo.acceptPending(p)
        assertTrue(repo.pendings().isEmpty())
        assertEquals(200_000_00L, repo.summary(repo.currentPeriod()).income)
    }
}
