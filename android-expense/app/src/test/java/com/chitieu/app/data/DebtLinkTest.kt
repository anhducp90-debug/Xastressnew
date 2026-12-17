package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.I18n
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DebtLinkTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val repo = Repository(ctx)
    private val now = System.currentTimeMillis()

    @Before fun vietnamese() = I18n.apply(ctx, "vi")

    private suspend fun tx(type: TxType, amount: Long, note: String) =
        Transaction(periodId = repo.currentPeriod().id, type = type, amount = amount, note = note, createdAt = now)

    @Test fun detectsLoansAndRepayments() {
        val minh = Debt(id = 7, direction = DebtDirection.OWED_TO_ME, person = "Minh", amount = 500_00, note = "", createdAt = 0, dueAt = null)
        val lan = Debt(id = 8, direction = DebtDirection.I_OWE, person = "Chị Lan", amount = 2_000_00, note = "", createdAt = 0, dueAt = null)
        val oleg = Debt(id = 9, direction = DebtDirection.OWED_TO_ME, person = "Олег", amount = 3_000_00, note = "", createdAt = 0, dueAt = null)
        val open = listOf(minh, lan, oleg)
        fun d(type: TxType, note: String, amount: Long = 100_00, strict: Boolean = false) = DebtDetector.detect(type, amount, note, open, strict)

        // Cho mượn = CHI → khoản nợ mới "người khác nợ tôi"
        assertEquals(DebtAction.NewDebt("Tuấn"), d(TxType.EXPENSE, "Cho Tuấn mượn tiền mua xe"))
        assertEquals(DebtAction.NewDebt("John"), d(TxType.EXPENSE, "Lent to John for rent"))
        // Đi vay = THU → khoản nợ mới "tôi nợ"
        assertEquals(DebtAction.NewDebt("Anh Hùng"), d(TxType.INCOME, "Vay anh Hùng 5tr"))
        assertEquals(DebtAction.NewDebt("Sarah"), d(TxType.INCOME, "Borrowed from Sarah"))
        assertEquals(DebtAction.NewDebt("Ивана"), d(TxType.INCOME, "Занял у Ивана"))
        // Trả nợ
        assertEquals(DebtAction.Repay(7), d(TxType.INCOME, "Minh trả nợ"))
        assertEquals(DebtAction.Repay(8), d(TxType.EXPENSE, "Trả nợ chị Lan"))
        // Chỉ khớp tên (đuôi biến cách tiếng Nga), số tiền không vượt số còn nợ
        assertEquals(DebtAction.Repay(9), d(TxType.INCOME, "Перевод от Олега О.", strict = true))
        assertEquals(DebtAction.None, d(TxType.INCOME, "Перевод от Олега О.", amount = 9_000_00, strict = true))
        // Không liên quan
        assertEquals(DebtAction.None, d(TxType.EXPENSE, "Ăn trưa cafe"))
        assertEquals(DebtAction.None, d(TxType.INCOME, "Lương tháng 12"))
        // "Minh" không khớp nhầm với "Minhon"
        assertTrue(!DebtDetector.mentions(" minhon store ", "Minh"))
    }

    @Test fun lendingExpenseCreatesDebtAndStaysInSync() = runBlocking {
        val id = repo.saveWithDebt(tx(TxType.EXPENSE, 1_000_00, "Cho Minh mượn"), DebtAction.NewDebt("Minh", now + 86_400_000))
        val debt = repo.debts().single()
        assertEquals(DebtDirection.OWED_TO_ME, debt.direction)
        assertEquals("Minh", debt.person)
        assertEquals(1_000_00L, debt.amount)
        assertEquals(1_000_00L, repo.summary(repo.currentPeriod()).expense)
        assertNull(repo.debtLink(id)!!.paymentId)

        // Được trả một phần = THU → ghi vào lần trả
        val payTx = repo.saveWithDebt(tx(TxType.INCOME, 400_00, "Minh trả nợ"), DebtAction.Repay(debt.id))
        assertEquals(400_00L, repo.debt(debt.id)!!.paid)
        assertNotNull(repo.debtLink(payTx)!!.paymentId)

        // Sửa số tiền của khoản chi gốc → Sổ nợ đổi theo
        repo.save(repo.transaction(id)!!.copy(amount = 1_200_00))
        assertEquals(1_200_00L, repo.debt(debt.id)!!.amount)
        // Sửa lần trả
        repo.save(repo.transaction(payTx)!!.copy(amount = 500_00))
        assertEquals(500_00L, repo.debt(debt.id)!!.paid)

        // Xoá lần trả (khoản thu) → lần trả trong Sổ nợ mất theo
        repo.delete(repo.transaction(payTx)!!)
        assertEquals(0L, repo.debt(debt.id)!!.paid)
        // Xoá khoản chi gốc → khoản nợ bị xoá
        repo.delete(repo.transaction(id)!!)
        assertTrue(repo.debts().isEmpty())
    }

    @Test fun debtCreatedInDebtBookIsLinkedBothWays() = runBlocking {
        val debtId = repo.saveDebt(
            Debt(direction = DebtDirection.I_OWE, person = "Lan", amount = 2_000_00, note = "", createdAt = now, dueAt = null),
            recordTransaction = true,
        )
        val t = repo.transactions(repo.currentPeriod().id).single()
        assertEquals(TxType.INCOME, t.type) // đi vay = khoản thu
        assertEquals(debtId, repo.debtLink(t.id)!!.debt.id)
        repo.saveDebt(repo.debt(debtId)!!.copy(amount = 2_500_00))
        assertEquals(2_500_00L, repo.transaction(t.id)!!.amount)
    }

    @Test fun notificationAutoAddRecordsLoan() = runBlocking {
        val text = "Вы одолжили Петру 1 500 ₽"
        val parsed = NotificationParser.Result(TxType.EXPENSE, 1_500_00, "Одолжил Петру", "RUB")
        repo.ingest("ru.sberbankmobile", "Сбер", parsed, text, now, autoAdd = true)
        val d = repo.debts().single()
        assertEquals(DebtDirection.OWED_TO_ME, d.direction)
        assertEquals("Петру", d.person)
    }

    /** Luồng giọng nói: câu nói → khoản thu/chi + Sổ nợ (như hộp xác nhận làm khi bấm Lưu). */
    @Test fun voiceEntryUpdatesDebtBook() = runBlocking {
        suspend fun say(text: String) {
            val r = VoiceParser.parse(text)
            val action = DebtDetector.detect(r.type!!, r.amount!!, "${r.note} ${r.transcript}", repo.openDebts(), strict = false)
            repo.saveWithDebt(tx(r.type!!, r.amount!!, r.note), action)
        }
        say("Chi 3000 rub cho Minh mượn")
        val d = repo.debts().single()
        assertEquals(DebtDirection.OWED_TO_ME, d.direction)
        assertEquals("Minh", d.person)
        assertEquals(3000_00L, d.amount)
        say("Thu 1000 rub Minh trả nợ")
        assertEquals(1000_00L, repo.debt(d.id)!!.paid)
        say("Thu 5000 rub từ quỹ cá nhân")
        assertEquals(1, repo.debts().size)
        val s = repo.summary(repo.currentPeriod())
        assertEquals(6000_00L, s.income)
        assertEquals(3000_00L, s.expense)
    }
}
