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
    fun formatting() {
        assertEquals("1.234.567", groupDigits(1_234_567))
        assertEquals("-300.000", groupDigits(-300_000))
        assertEquals("0", groupDigits(0))
    }
}
