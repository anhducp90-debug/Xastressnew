package com.chitieu.app.data

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val repo = Repository(ctx)

    @Test
    fun exportThenRestoreRoundTrip() = runBlocking {
        val img = File(repo.billDir, "bill_a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val p = repo.currentPeriod()
        repo.save(Transaction(periodId = p.id, type = TxType.INCOME, amount = 85_000_00, note = "Зарплата", createdAt = 1))
        repo.save(Transaction(periodId = p.id, type = TxType.EXPENSE, amount = 450_00, note = "Пятёрочка", createdAt = 2, imagePath = img.absolutePath))
        repo.settle(carryOver = true)
        repo.save(Transaction(periodId = repo.currentPeriod().id, type = TxType.EXPENSE, amount = 100_00, note = "Метро", createdAt = 3))
        AppSettings.updateCurrency(CURRENCIES.first { it.code == "RUB" })
        val debtId = repo.saveDebt(Debt(direction = DebtDirection.I_OWE, person = "Олег", amount = 7_000_00, note = "", createdAt = 1, dueAt = 99))
        repo.addPayment(repo.debt(debtId)!!, 2_000_00, 3, "", recordTransaction = false)

        // Dữ liệu game
        repo.setProfile("active_pet", "pet_mimi")
        repo.grant("item:hat_scholar", 120, -40, "test", petId = "pet_mimi")
        repo.db.execSQL("INSERT INTO pet_equipment(pet_id, slot, item_id) VALUES('pet_mimi','head','hat_scholar')")
        repo.setPlaced("lamp_warm", true)

        val file = File(ctx.cacheDir, "b.zip")
        val info = Backup.export(ctx, repo, Uri.fromFile(file))
        assertEquals(3, info.transactions)
        assertEquals(2, info.periods)
        assertEquals(1, info.images)

        // Làm thay đổi dữ liệu sau khi sao lưu
        repo.save(Transaction(periodId = repo.currentPeriod().id, type = TxType.EXPENSE, amount = 999_00, note = "x", createdAt = 4))
        img.delete()
        repo.deleteDebt(debtId)
        repo.resetGame()
        AppSettings.updateCurrency(CURRENCIES.first { it.code == "VND" })

        assertEquals(3, Backup.inspect(ctx, Uri.fromFile(file)).transactions)
        Backup.restore(ctx, repo, Uri.fromFile(file))

        val cur = repo.currentPeriod()
        val s = repo.summary(cur)
        assertEquals(85_000_00 - 450_00L, cur.carryIn)
        assertEquals(100_00L, s.expense)
        val closed = repo.closedPeriods().single()
        val oldTx = repo.transactions(closed.id)
        assertEquals(2, oldTx.size)
        val withImg = oldTx.single { it.imagePath != null }
        assertTrue(File(withImg.imagePath!!).readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals("RUB", AppSettings.currency.code)
        val d = repo.debts().single()
        assertEquals("Олег", d.person)
        assertEquals(5_000_00L, d.remaining)
        assertEquals(99L, d.dueAt)
        assertEquals("pet_mimi", repo.profile("active_pet"))
        assertEquals("hat_scholar", repo.equipment("pet_mimi")["head"])
        assertEquals(GameWallet(120, -40), repo.wallet())
        assertTrue("lamp_warm" in repo.roomItems())
        assertEquals(120, repo.petXp(com.chitieu.app.life.Catalog.get(ctx).character("pet_mimi"), com.chitieu.app.life.Catalog.get(ctx)))
    }

    @Test
    fun rejectsForeignZipAndPathTraversal() = runBlocking {
        val file = File(ctx.cacheDir, "evil.zip")
        ZipOutputStream(file.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("data.json")); z.write("""{"app":"Other"}""".toByteArray()); z.closeEntry()
        }
        val err = runCatching { Backup.inspect(ctx, Uri.fromFile(file)) }.exceptionOrNull()
        assertTrue(err?.message?.contains("WIMM") == true)

        val p = repo.currentPeriod()
        repo.save(Transaction(periodId = p.id, type = TxType.INCOME, amount = 1_00, note = "keep", createdAt = 1))
        ZipOutputStream(file.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("data.json"))
            z.write("""{"app":"WIMM","format":1,"createdAt":1,"periods":[{"id":1,"startAt":1,"endAt":null,"carryIn":0,"totalIncome":0,"totalExpense":0,"balance":0,"carriedOver":false}],"transactions":[]}""".toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("bills/../../evil.txt")); z.write(byteArrayOf(9)); z.closeEntry()
        }
        Backup.restore(ctx, repo, Uri.fromFile(file))
        assertTrue(!File(ctx.filesDir.parentFile, "evil.txt").exists())
        assertTrue(!File(ctx.filesDir, "evil.txt").exists())
        assertEquals(0, repo.transactions(repo.currentPeriod().id).size)
    }
}
