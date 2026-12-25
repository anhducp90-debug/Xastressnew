package com.chitieu.app.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.I18n
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WalletTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val now = System.currentTimeMillis()

    @Before fun vietnamese() = I18n.apply(ctx, "vi")

    private suspend fun Repository.add(type: TxType, amount: Long, wallet: Long = 0, note: String = "") =
        save(Transaction(periodId = currentPeriod().id, type = type, amount = amount, note = note, createdAt = now, walletId = wallet))

    @Test fun defaultWalletAndBalances() = runBlocking {
        val repo = Repository(ctx)
        val main = repo.wallets().single()
        assertEquals("Ví chính", main.name)
        assertTrue(main.isDefault)
        // giao dịch không chọn ví → ví mặc định
        val id = repo.add(TxType.INCOME, 1_000_00)
        assertEquals(main.id, repo.transaction(id)!!.walletId)

        val salary = repo.saveWallet(Wallet(name = "Lương", icon = "salary", initial = 500_00))
        val savings = repo.saveWallet(Wallet(name = "Tiết kiệm", icon = "savings"))
        repo.add(TxType.INCOME, 50_000_00, salary)
        repo.add(TxType.EXPENSE, 3_000_00, salary, "Mua quần áo")
        repo.transfer(salary, savings, 10_000_00, "Để dành")

        val st = repo.walletStats().associateBy { it.wallet.id }
        assertEquals(1_000_00L, st.getValue(main.id).balance)
        assertEquals(500_00L + 50_000_00 - 3_000_00 - 10_000_00, st.getValue(salary).balance)
        assertEquals(10_000_00L, st.getValue(savings).balance)
        assertEquals(50_000_00L, st.getValue(salary).monthIn)
        assertEquals(3_000_00L, st.getValue(salary).monthOut)
        // chuyển tiền không phải thu/chi: tổng thu/chi kỳ hiện tại (mọi ví) không đổi
        val s = repo.overview()
        assertEquals(51_000_00L, s.income)
        assertEquals(3_000_00L, s.expense)
        // lịch sử ví gồm cả lần chuyển
        assertEquals(3, repo.walletEntries(salary).size)
    }

    @Test fun defaultSwitchArchiveAndDelete() = runBlocking {
        val repo = Repository(ctx)
        val cash = repo.saveWallet(Wallet(name = "Tiền mặt"), makeDefault = true)
        assertEquals(cash, repo.wallets().first { it.isDefault }.id)
        repo.add(TxType.EXPENSE, 100_00)
        assertEquals(cash, repo.transactions(repo.currentPeriod().id).single().walletId)
        // ví trống → xoá hẳn; ví có giao dịch → lưu trữ, giữ lịch sử
        val empty = repo.saveWallet(Wallet(name = "Trống"))
        assertTrue(repo.removeWallet(empty))
        assertFalse(repo.removeWallet(cash))
        assertTrue(repo.wallets().none { it.id == cash })
        assertTrue(repo.wallets(includeArchived = true).first { it.id == cash }.archived)
        // luôn còn đúng một ví mặc định
        assertEquals(1, repo.wallets().count { it.isDefault })
    }

    @Test fun bankAppRemembersWallet() = runBlocking {
        val repo = Repository(ctx)
        val card = repo.saveWallet(Wallet(name = "Thẻ Sber", icon = "card"))
        repo.rememberAppWallet("ru.sberbankmobile", card)
        repo.ingest("ru.sberbankmobile", "Сбер", NotificationParser.Result(TxType.EXPENSE, 450_00, "Покупка", "RUB"), "x", now, autoAdd = true)
        assertEquals(card, repo.openTransactions().single().walletId)
    }

    @Test fun backupRoundTripAndOldBackups() = runBlocking {
        val repo = Repository(ctx)
        val a = repo.saveWallet(Wallet(name = "A", color = 0xFF2F6FDB, initial = 7_00))
        val b = repo.saveWallet(Wallet(name = "B"))
        repo.add(TxType.INCOME, 100_00, a)
        repo.transfer(a, b, 30_00, "")
        val json = repo.exportJson()
        repo.importJson(JSONObject(json.toString()), File(ctx.filesDir, "img"))
        val st = repo.walletStats().associateBy { it.wallet.name }
        assertEquals(77_00L, st.getValue("A").balance)
        assertEquals(30_00L, st.getValue("B").balance)
        // bản sao lưu cũ (chưa có ví): mọi giao dịch vào "Ví chính"
        json.remove("wallets"); json.remove("transfers")
        val txs = json.getJSONArray("transactions")
        for (i in 0 until txs.length()) txs.getJSONObject(i).remove("walletId")
        repo.importJson(JSONObject(json.toString()), File(ctx.filesDir, "img"))
        val w = repo.walletStats().single()
        assertEquals("Ví chính", w.wallet.name)
        assertEquals(100_00L, w.balance)
    }

    @Test fun upgradeFromVersion6KeepsTransactions() = runBlocking {
        // DB của bản cũ (v6, chưa có ví)
        val f = ctx.getDatabasePath("chitieu.db"); f.parentFile?.mkdirs(); f.delete()
        SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            db.execSQL("CREATE TABLE periods(id INTEGER PRIMARY KEY AUTOINCREMENT, start_at INTEGER NOT NULL, end_at INTEGER, carry_in INTEGER NOT NULL DEFAULT 0, total_income INTEGER NOT NULL DEFAULT 0, total_expense INTEGER NOT NULL DEFAULT 0, balance INTEGER NOT NULL DEFAULT 0, carried_over INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE transactions(id INTEGER PRIMARY KEY AUTOINCREMENT, period_id INTEGER NOT NULL, type TEXT NOT NULL, amount INTEGER NOT NULL, note TEXT NOT NULL, created_at INTEGER NOT NULL, image_path TEXT)")
            db.execSQL("INSERT INTO periods(id, start_at) VALUES(1, $now)")
            db.execSQL("INSERT INTO transactions(period_id, type, amount, note, created_at) VALUES(1, 'INCOME', 2500000, 'Lương', $now)")
            db.version = 6
        }
        val repo = Repository(ctx)
        val tx = repo.transactions(1).single()
        assertEquals(2_500_000L, tx.amount)
        val w = repo.walletStats().single()
        assertEquals(tx.walletId, w.wallet.id)
        assertEquals(2_500_000L, w.balance)
    }

    @Test fun settingsReorderRestoreAndAppMapping() = runBlocking {
        val repo = Repository(ctx)
        val main = repo.wallets().single().id
        val a = repo.saveWallet(Wallet(name = "A"))
        val b = repo.saveWallet(Wallet(name = "B"))
        repo.reorderWallets(listOf(b, main, a))
        assertEquals(listOf(b, main, a), repo.wallets().map { it.id })
        // lưu trữ rồi khôi phục
        repo.add(TxType.INCOME, 10_00, a)
        assertFalse(repo.removeWallet(a))
        assertEquals(listOf(b, main), repo.wallets().map { it.id })
        repo.saveWallet(repo.wallet(a)!!.copy(archived = false), makeDefault = false)
        assertTrue(repo.wallets().any { it.id == a })
        assertEquals(10_00L, repo.walletStats().first { it.wallet.id == a }.balance)
        // gán / bỏ gán ví cho app ngân hàng
        repo.rememberAppWallet("ru.sberbankmobile", b)
        assertEquals(listOf("ru.sberbankmobile" to b), repo.appWallets())
        repo.forgetAppWallet("ru.sberbankmobile")
        assertTrue(repo.appWallets().isEmpty())
        assertEquals(null, repo.walletForApp("ru.sberbankmobile"))
    }

    @Test fun settleEachWalletSeparately() = runBlocking {
        val repo = Repository(ctx)
        val a = repo.saveWallet(Wallet(name = "Lương", initial = 50_00))
        val b = repo.saveWallet(Wallet(name = "Tiền mặt"))
        repo.add(TxType.INCOME, 100_00, a)
        repo.add(TxType.EXPENSE, 30_00, b)
        repo.transfer(a, b, 20_00, "")
        val sa = repo.walletSummary(a)
        assertEquals(100_00L, sa.income)
        assertEquals(30_00L, sa.adjust) // số dư đầu 50 − chuyển đi 20
        assertEquals(130_00L, sa.balance)

        // quyết toán ví Lương, không chuyển: ví về 0, ví Tiền mặt giữ nguyên
        val done = repo.settle(carryOver = false, walletId = a)
        assertEquals(130_00L, done.balance)
        val st = repo.walletStats().associateBy { it.wallet.id }
        assertEquals(0L, st.getValue(a).balance)
        assertEquals(-10_00L, st.getValue(b).balance)
        assertEquals(1, repo.closedPeriods().size)
        assertEquals(a, repo.closedPeriods().single().walletId)
        assertEquals(130_00L, repo.closedPeriods().single().balance)

        // quyết toán ví Tiền mặt, ghi nợ sang kỳ sau
        repo.settle(carryOver = true, walletId = b)
        val nb = repo.walletSummary(b)
        assertEquals(-10_00L, nb.period.carryIn)
        assertEquals(-10_00L, nb.balance)
        assertEquals(0L, nb.income)

        // giao dịch mới vào kỳ mới của đúng ví; Trang chủ cộng tổng các ví
        repo.add(TxType.INCOME, 5_00, a)
        val ov = repo.overview()
        assertEquals(5_00L, ov.income)
        assertEquals(-5_00L, ov.balance) // ví chính 0 + Lương 5 + Tiền mặt −10
        assertEquals(1, repo.openTransactions().size)
    }

    @Test fun editingWalletMovesToItsPeriod() = runBlocking {
        val repo = Repository(ctx)
        val a = repo.saveWallet(Wallet(name = "A"))
        val b = repo.saveWallet(Wallet(name = "B"))
        val id = repo.add(TxType.EXPENSE, 10_00, a)
        val tx = repo.transaction(id)!!
        assertEquals(repo.walletSummary(a).period.id, tx.periodId)
        repo.save(tx.copy(walletId = b))
        assertEquals(repo.walletSummary(b).period.id, repo.transaction(id)!!.periodId)
        assertEquals(0L, repo.walletSummary(a).expense)
        assertEquals(10_00L, repo.walletSummary(b).expense)
    }

    @Test fun oldSharedPeriodIsSplitByWallet() = runBlocking {
        // dữ liệu bản 5.7: một kỳ chung chứa giao dịch của nhiều ví
        val repo = Repository(ctx)
        val shared = repo.currentPeriod().id
        val b = repo.saveWallet(Wallet(name = "B"))
        repo.db.execSQL("INSERT INTO transactions(period_id, type, amount, note, created_at, wallet_id) VALUES($shared, 'INCOME', 700, 'x', $now, $b)")
        repo.db.normalizePeriods()
        val moved = repo.walletSummary(b)
        assertTrue(moved.period.id != shared)
        assertEquals(700L, moved.income)
        assertEquals(0L, repo.summary(repo.currentPeriod()).income)
    }

    @Test fun voiceMentionsWallet() {
        val ws = listOf(Wallet(id = 1, name = "Ví chính"), Wallet(id = 2, name = "Tiền mặt"), Wallet(id = 3, name = "Quỹ cá nhân"))
        assertEquals(2L, findWalletMention("Chi 3000 rub từ tiền mặt mua quần áo", ws)?.id)
        assertEquals(3L, findWalletMention("Thu 5000 rub từ quỹ cá nhân", ws)?.id)
        assertEquals(null, findWalletMention("Chi 200 ăn trưa", ws))
    }
}
