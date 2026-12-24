package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.life.Catalog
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LifeTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val repo = Repository(ctx)
    private val cat = Catalog.get(ctx)
    private val today = LocalDate.now(zone())

    @Before fun enable() = AppSettings.updateLifeEnabled(true)

    private suspend fun record(at: Long = System.currentTimeMillis()) =
        repo.save(Transaction(periodId = repo.currentPeriod().id, type = TxType.EXPENSE, amount = 100_00, note = "x", createdAt = at))

    private suspend fun missions() = Life.evaluate(repo.missionFacts(today), cat)
    private suspend fun st(id: String) = missions().first { it.def.id == id }.status
    private suspend fun keyOf(id: String) = missions().first { it.def.id == id }.key

    @Test fun levelCurveFromEconomyJson() {
        assertEquals(60, cat.economy.maxLevel)
        assertEquals(1, Life.levelInfo(0, cat).level)
        assertEquals(1, Life.levelInfo(99, cat).level)
        assertEquals(2, Life.levelInfo(100, cat).level)       // 100 XP cho cấp 1→2
        assertEquals(3, Life.levelInfo(230, cat).level)       // +130 cho 2→3
        assertEquals(60, Life.levelInfo(10_000_000, cat).level)
        assertTrue(Life.levelInfo(10_000_000, cat).maxed)
    }

    @Test fun packMissionsAreUsedWithTheirIdsAndRewards() = runBlocking {
        val ids = missions().map { it.def.id }
        for (id in listOf("daily_record_one", "daily_review_overview", "weekly_track_five_days", "monthly_budget_review", "savings_milestone_25", "daily_three_claimed"))
            assertTrue(id, id in ids)
        val rec = missions().first { it.def.id == "daily_record_one" }
        assertEquals(10, rec.def.xp); assertTrue(rec.def.fromPack)
    }

    @Test fun recordMissionIdempotentAndValidated() = runBlocking {
        assertEquals(MissionStatus.AVAILABLE, st("daily_record_one"))
        assertFalse(repo.claim(keyOf("daily_record_one"), cat, today).granted) // chỉ bấm nút không đủ
        record(); record()
        assertEquals(MissionStatus.COMPLETED, st("daily_record_one"))
        assertTrue(repo.claim(keyOf("daily_record_one"), cat, today).granted)
        assertFalse(repo.claim(keyOf("daily_record_one"), cat, today).granted) // không nhận trùng
        assertEquals(10, repo.wallet().xp)
    }

    @Test fun deletedBackdatedAndAutoTransactions() = runBlocking {
        val id = record()
        assertEquals(MissionStatus.COMPLETED, st("daily_record_one"))
        repo.delete(repo.transaction(id)!!)
        assertEquals(MissionStatus.AVAILABLE, st("daily_record_one"))
        record(at = today.minusDays(10).startMs()) // ngày ghi lùi vẫn tính theo lúc tạo
        assertEquals(MissionStatus.COMPLETED, st("daily_record_one"))
        repo.resetGame()
        repo.saveDebt(Debt(direction = DebtDirection.I_OWE, person = "A", amount = 1_000_00, note = "", createdAt = 1, dueAt = null), recordTransaction = true)
        assertEquals(MissionStatus.AVAILABLE, st("daily_record_one")) // vay nợ không được thưởng
    }

    @Test fun nothingRecordedWhenDisabled() = runBlocking {
        AppSettings.updateLifeEnabled(false); record(); AppSettings.updateLifeEnabled(true)
        assertEquals(MissionStatus.AVAILABLE, st("daily_record_one"))
    }

    @Test fun dailySoftCapFromEconomy() = runBlocking {
        repo.grant("seed", cat.economy.dailyXpCap - 5, cat.economy.dailyGemCap, "seed")
        record()
        val r = repo.claim(keyOf("daily_record_one"), cat, today)
        assertTrue(r.granted); assertTrue(r.capped)
        assertEquals(cat.economy.dailyXpCap, repo.wallet().xp) // chỉ cộng 5 XP còn lại của ngày
    }

    @Test fun dailyThreeClaimedNeedsThreeClaims() = runBlocking {
        val g = repo.saveGoal(Goal(name = "Quỹ", target = 100_000_00, createdAt = 1, deadline = null))
        repo.contribute(g, 1_000_00); record(); repo.recordEvent(GameEvent.REPORT_VIEWED)
        assertEquals(MissionStatus.AVAILABLE, st("daily_three_claimed"))
        for (id in listOf("daily_record_one", "daily_review_overview", "wimm_savings_step")) assertTrue(repo.claim(keyOf(id), cat, today).granted)
        assertEquals(MissionStatus.COMPLETED, st("daily_three_claimed"))
    }

    @Test fun savingsMilestoneOncePerGoalAndNotForBrandNewGoal() = runBlocking {
        val newGoal = repo.saveGoal(Goal(name = "Mới", target = 100_00, createdAt = System.currentTimeMillis(), deadline = null))
        repo.contribute(newGoal, 50_00)
        val m = missions().first { it.key == "milestone:savings_milestone_25:goal:$newGoal" }
        assertEquals(MissionStatus.IN_PROGRESS, m.status) // chống tạo mục tiêu nhỏ để lấy thưởng ngay
        val old = repo.saveGoal(Goal(name = "Cũ", target = 100_00, createdAt = System.currentTimeMillis() - 2 * Life.DAY_MS, deadline = null))
        repo.contribute(old, 30_00)
        val k = "milestone:savings_milestone_25:goal:$old"
        assertTrue(repo.claim(k, cat, today).granted)
        assertFalse(repo.claim(k, cat, today).granted)
    }

    @Test fun unlockMissionAndCollection() = runBlocking {
        val mimi = cat.character("pet_mimi")
        assertFalse(repo.selectPet(mimi, cat)) // chưa mở khoá
        for (i in 0 until 3) record(at = System.currentTimeMillis()).also {
            repo.db.execSQL("UPDATE game_events SET at=at-${i * Life.DAY_MS} WHERE ref=$it")
        }
        val u = missions().first { it.def.id == "unlock_mimi" }
        assertEquals(MissionStatus.COMPLETED, u.status)
        val r = repo.claim(u.key, cat, today)
        assertEquals("pet_mimi", r.unlockedCharacter)
        assertTrue(repo.selectPet(mimi, cat))
        assertEquals("pet_mimi", repo.profile("active_pet"))
    }

    @Test fun achievementsUnlockAchievementCharacters() = runBlocking {
        record(); repo.recordEvent(GameEvent.REPORT_VIEWED)
        val got = repo.grantAutomatic(repo.missionFacts(today), 0, cat)
        assertTrue(got.contains("Thành tựu First Step"))
        assertEquals(2, repo.achievements().count { it.earnedAt != null })
        assertTrue(repo.selectPet(cat.character("pet_lumi"), cat)) // cần 1 thành tựu
        assertTrue(repo.selectPet(cat.character("pet_nori"), cat)) // cần 2 thành tựu
        assertFalse(repo.selectPet(cat.character("pet_aria"), cat)) // cần 3
        assertEquals(emptyList<String>(), repo.grantAutomatic(repo.missionFacts(today), 0, cat)) // không trao lại
    }

    @Test fun petXpUsesMultiplierAndEvolves() = runBlocking {
        val wimmi = cat.character("pet_wimmi")
        repo.grant("a", 1000, 0, "test", petId = "pet_wimmi")
        val lv = Life.levelInfo(repo.petXp(wimmi, cat), cat).level
        assertEquals("young", wimmi.stageFor(lv).id) // 1000 XP -> cấp 6 -> Young
        val aria = cat.character("pet_aria")
        repo.grant("b", 100, 0, "test", petId = "pet_aria")
        assertEquals(120, repo.petXp(aria, cat)) // ×1.2
        assertEquals(0, repo.petXp(cat.character("pet_mimi"), cat))
    }

    @Test fun inventoryBuyEquipAndPlace() = runBlocking {
        val wimmi = cat.character("pet_wimmi")
        repo.ensureDefaultEquipment(wimmi, cat)
        assertEquals("outfit_signature_scarf", repo.equipment("pet_wimmi")["neck"]) // default_equipment
        val hat = cat.item("hat_scholar")!!
        assertEquals("Cần đạt cấp 3", repo.buyItem(hat, cat))
        repo.grant("xp", 300, 60, "test")
        assertNull(repo.buyItem(hat, cat))
        assertEquals("Bạn đã có vật phẩm này", repo.buyItem(hat, cat))
        assertEquals(20, repo.wallet().gems)
        assertNull(repo.equip(wimmi, hat, cat))
        assertEquals("hat_scholar", repo.equipment("pet_wimmi")["head"])
        val glasses = cat.item("glasses_round")!! // cùng ô "head" -> thay mũ
        repo.grant("g", 0, 40, "test"); assertNull(repo.buyItem(glasses, cat)); assertNull(repo.equip(wimmi, glasses, cat))
        assertEquals("glasses_round", repo.equipment("pet_wimmi")["head"])
        assertEquals("Vật phẩm này không mặc được", repo.equip(wimmi, cat.item("bed_mossy")!!, cat))
        repo.setPlaced("bed_mossy", true); assertTrue("bed_mossy" in repo.roomItems())
        val before = repo.summary(repo.currentPeriod())
        repo.resetGame()
        assertEquals(GameWallet(0, 0), repo.wallet())
        assertTrue(repo.equipment("pet_wimmi").isEmpty())
        assertEquals(before, repo.summary(repo.currentPeriod())) // tài chính không đổi
    }

    @Test fun streakWithRestDay() {
        val d = LocalDate.of(2026, 12, 17)
        assertEquals(4, Life.streak(setOf(d.minusDays(1), d.minusDays(2), d.minusDays(4), d.minusDays(5)), d))
        assertEquals(1, Life.streak(setOf(d, d.minusDays(3)), d))
    }
}
