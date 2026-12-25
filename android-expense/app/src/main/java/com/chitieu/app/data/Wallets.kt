package com.chitieu.app.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.chitieu.app.t
import com.chitieu.app.tk
import java.util.Calendar

/**
 * Ví = một nguồn tiền (Lương, Tiền mặt, Thẻ ngân hàng, Tiết kiệm…).
 * Mỗi khoản thu chảy vào một ví, mỗi khoản chi lấy từ một ví; chuyển tiền giữa các ví không phải thu hay chi.
 * Số dư ví = số dư ban đầu + thu − chi + chuyển vào − chuyển ra (mọi thời gian, không phụ thuộc kỳ quyết toán).
 */
data class Wallet(
    val id: Long = 0,
    val name: String,
    val icon: String = "wallet",
    val color: Long = 0xFF16845D,
    /** Số dư ban đầu khi tạo ví (đơn vị 1/100). */
    val initial: Long = 0,
    val isDefault: Boolean = false,
    val archived: Boolean = false,
    val sort: Int = 0,
)

data class WalletStat(val wallet: Wallet, val balance: Long, val monthIn: Long, val monthOut: Long)

data class Transfer(val id: Long = 0, val from: Long, val to: Long, val amount: Long, val note: String, val createdAt: Long)

/** Một dòng trong lịch sử ví: khoản thu/chi hoặc lần chuyển tiền. */
sealed interface WalletEntry {
    val at: Long
    data class Tx(val tx: Transaction) : WalletEntry { override val at get() = tx.createdAt }
    data class Move(val transfer: Transfer, val incoming: Boolean) : WalletEntry { override val at get() = transfer.createdAt }
}

/** Biểu tượng và màu cho ví. */
val WALLET_ICONS = listOf("wallet", "card", "cash", "salary", "savings", "gift", "home", "invest", "travel", "shop")
val WALLET_COLORS = listOf(0xFF16845D, 0xFF2F6FDB, 0xFF7B5CD6, 0xFFD9548A, 0xFFE07B39, 0xFFC99A2E, 0xFF1E9AA6, 0xFF55626B)

/** Mẫu tạo ví nhanh (tên dịch khi hiển thị/tạo). */
data class WalletPreset(val nameKey: String, val icon: String, val color: Long)
val WALLET_PRESETS = listOf(
    WalletPreset(tk("Lương"), "salary", 0xFF16845D),
    WalletPreset(tk("Tiền mặt"), "cash", 0xFFC99A2E),
    WalletPreset(tk("Thẻ ngân hàng"), "card", 0xFF2F6FDB),
    WalletPreset(tk("Tiết kiệm"), "savings", 0xFFD9548A),
    WalletPreset(tk("Quỹ cá nhân"), "wallet", 0xFF7B5CD6),
    WalletPreset(tk("Kinh doanh"), "shop", 0xFFE07B39),
)

// ---------------------------------------------------------------- Lược đồ (DB v7)

internal fun createWalletTables(db: SQLiteDatabase) {
    db.execSQL(
        """CREATE TABLE wallets(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            icon TEXT NOT NULL DEFAULT 'wallet',
            color INTEGER NOT NULL,
            initial INTEGER NOT NULL DEFAULT 0,
            is_default INTEGER NOT NULL DEFAULT 0,
            archived INTEGER NOT NULL DEFAULT 0,
            sort INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL)"""
    )
    db.insert("wallets", null, ContentValues().apply {
        put("id", 1); put("name", t("Ví chính")); put("icon", "wallet"); put("color", 0xFF16845D)
        put("is_default", 1); put("created_at", System.currentTimeMillis())
    })
    // mọi giao dịch đã có thuộc "Ví chính"
    db.execSQL("ALTER TABLE transactions ADD COLUMN wallet_id INTEGER NOT NULL DEFAULT 1")
    db.execSQL("CREATE INDEX idx_tx_wallet ON transactions(wallet_id)")
    db.execSQL(
        """CREATE TABLE transfers(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            from_wallet INTEGER NOT NULL,
            to_wallet INTEGER NOT NULL,
            amount INTEGER NOT NULL,
            note TEXT NOT NULL DEFAULT '',
            created_at INTEGER NOT NULL)"""
    )
    // app ngân hàng → ví (app tự nhớ sau lần đầu người dùng chọn)
    db.execSQL("CREATE TABLE app_wallet(package TEXT PRIMARY KEY, wallet_id INTEGER NOT NULL)")
}

/** DB v8: mỗi ví một kỳ quyết toán riêng. */
internal fun createV8(db: SQLiteDatabase) {
    db.execSQL("ALTER TABLE periods ADD COLUMN wallet_id INTEGER NOT NULL DEFAULT 0")
    db.normalizePeriods()
}

/** Kỳ đang mở của ví; tạo mới (từ [startAt], số dư chuyển sang 0) nếu chưa có. */
internal fun SQLiteDatabase.openPeriodIdSync(walletId: Long, startAt: Long = System.currentTimeMillis()): Long {
    rawQuery("SELECT id FROM periods WHERE end_at IS NULL AND wallet_id=? ORDER BY id DESC LIMIT 1", arrayOf(walletId.toString()))
        .use { if (it.moveToFirst()) return it.getLong(0) }
    return insertOrThrow("periods", null, ContentValues().apply { put("start_at", startAt); put("carry_in", 0L); put("wallet_id", walletId) })
}

/**
 * Đưa dữ liệu cũ (một kỳ chung) về mô hình kỳ theo ví: kỳ chưa gắn ví thuộc ví mặc định;
 * giao dịch của ví khác trong kỳ đang mở chuyển sang kỳ đang mở của ví đó (kỳ đã đóng giữ nguyên).
 */
internal fun SQLiteDatabase.normalizePeriods() {
    val def = defaultWalletId()
    execSQL("UPDATE periods SET wallet_id=? WHERE wallet_id NOT IN (SELECT id FROM wallets)", arrayOf(def))
    val open = rawQuery("SELECT id, wallet_id, start_at FROM periods WHERE end_at IS NULL ORDER BY id", null)
        .use { c -> buildList { while (c.moveToNext()) add(Triple(c.getLong(0), c.getLong(1), c.getLong(2))) } }
    for ((pid, wid, start) in open) {
        val others = rawQuery("SELECT DISTINCT wallet_id FROM transactions WHERE period_id=? AND wallet_id<>?", arrayOf(pid.toString(), wid.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        for (w in others) {
            val target = openPeriodIdSync(w, start)
            execSQL("UPDATE transactions SET period_id=? WHERE period_id=? AND wallet_id=?", arrayOf(target, pid, w))
        }
    }
}

internal fun Cursor.toWallet() = Wallet(
    id = getLong(getColumnIndexOrThrow("id")),
    name = getString(getColumnIndexOrThrow("name")),
    icon = getString(getColumnIndexOrThrow("icon")),
    color = getLong(getColumnIndexOrThrow("color")),
    initial = getLong(getColumnIndexOrThrow("initial")),
    isDefault = getInt(getColumnIndexOrThrow("is_default")) == 1,
    archived = getInt(getColumnIndexOrThrow("archived")) == 1,
    sort = getInt(getColumnIndexOrThrow("sort")),
)

internal fun Cursor.toTransfer() = Transfer(
    id = getLong(getColumnIndexOrThrow("id")),
    from = getLong(getColumnIndexOrThrow("from_wallet")),
    to = getLong(getColumnIndexOrThrow("to_wallet")),
    amount = getLong(getColumnIndexOrThrow("amount")),
    note = getString(getColumnIndexOrThrow("note")),
    createdAt = getLong(getColumnIndexOrThrow("created_at")),
)

/** Ví mặc định (luôn tồn tại; tạo lại nếu thiếu). */
internal fun SQLiteDatabase.defaultWalletId(): Long {
    rawQuery("SELECT id FROM wallets WHERE is_default=1 AND archived=0 ORDER BY id LIMIT 1", null).use { if (it.moveToFirst()) return it.getLong(0) }
    rawQuery("SELECT id FROM wallets WHERE archived=0 ORDER BY sort, id LIMIT 1", null).use { if (it.moveToFirst()) {
        val id = it.getLong(0); execSQL("UPDATE wallets SET is_default=(id=?)", arrayOf(id)); return id } }
    return insert("wallets", null, ContentValues().apply {
        put("name", t("Ví chính")); put("icon", "wallet"); put("color", 0xFF16845D); put("is_default", 1); put("created_at", System.currentTimeMillis())
    })
}

/** 0 = ví mặc định. */
internal fun SQLiteDatabase.resolveWallet(id: Long): Long = if (id > 0) id else defaultWalletId()

private fun monthStart(): Long = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

// ---------------------------------------------------------------- Truy vấn

suspend fun Repository.wallets(includeArchived: Boolean = false): List<Wallet> = io {
    db.defaultWalletId()
    db.rawQuery("SELECT * FROM wallets ${if (includeArchived) "" else "WHERE archived=0"} ORDER BY archived, sort, id", null)
        .use { c -> buildList { while (c.moveToNext()) add(c.toWallet()) } }
}

suspend fun Repository.wallet(id: Long): Wallet? = io {
    db.rawQuery("SELECT * FROM wallets WHERE id=?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.toWallet() else null }
}

/** Số dư từng ví + thu/chi trong tháng này. */
suspend fun Repository.walletStats(includeArchived: Boolean = false): List<WalletStat> {
    val list = wallets(includeArchived)
    return io {
        val ms = monthStart().toString()
        list.map { w ->
            val id = w.id.toString()
            fun sum(sql: String, vararg a: String) = db.rawQuery(sql, a).use { if (it.moveToFirst()) it.getLong(0) else 0L }
            val mi = sum("SELECT COALESCE(SUM(amount),0) FROM transactions WHERE wallet_id=? AND type='INCOME' AND created_at>=?", id, ms)
            val mo = sum("SELECT COALESCE(SUM(amount),0) FROM transactions WHERE wallet_id=? AND type='EXPENSE' AND created_at>=?", id, ms)
            // số dư = còn lại của kỳ đang mở của ví (sau quyết toán: chuyển sang hoặc về 0)
            WalletStat(w, summaryOf(ensureOpenPeriod(w.id)).balance, mi, mo)
        }
    }
}

/** Kỳ đang mở của một ví (thu, chi, chuyển ví, còn lại). */
suspend fun Repository.walletSummary(walletId: Long): Summary = io { summaryOf(ensureOpenPeriod(walletId)) }

/** Tổng kỳ hiện tại của tất cả ví đang dùng (thẻ lớn ở Trang chủ). */
suspend fun Repository.overview(): Summary {
    val ws = wallets()
    return io {
        val list = ws.map { summaryOf(ensureOpenPeriod(it.id)) }
        Summary(
            Period(0, list.minOfOrNull { it.period.startAt } ?: System.currentTimeMillis(), null, list.sumOf { it.period.carryIn }),
            list.sumOf { it.income }, list.sumOf { it.expense }, list.sumOf { it.adjust },
        )
    }
}

/** Giao dịch trong kỳ đang mở của các ví đang dùng. */
suspend fun Repository.openTransactions(): List<Transaction> = io {
    db.rawQuery(
        "SELECT t.* FROM transactions t JOIN periods p ON p.id=t.period_id JOIN wallets w ON w.id=p.wallet_id " +
            "WHERE p.end_at IS NULL AND w.archived=0 ORDER BY t.created_at DESC, t.id DESC", null,
    ).use { c -> buildList { while (c.moveToNext()) add(c.toTx()) } }
}

/** Tạo hoặc sửa ví. [makeDefault] = đặt làm ví mặc định. */
suspend fun Repository.saveWallet(w: Wallet, makeDefault: Boolean = w.isDefault): Long = io {
    val v = ContentValues().apply {
        put("name", w.name.trim().ifBlank { t("Ví mới") }); put("icon", w.icon); put("color", w.color); put("initial", w.initial)
        put("archived", if (w.archived) 1 else 0)
    }
    val id = if (w.id == 0L) {
        v.put("created_at", System.currentTimeMillis())
        v.put("sort", db.rawQuery("SELECT COALESCE(MAX(sort),0)+1 FROM wallets", null).use { it.moveToFirst(); it.getInt(0) })
        db.insertOrThrow("wallets", null, v)
    } else {
        db.update("wallets", v, "id=?", arrayOf(w.id.toString())); w.id
    }
    if (makeDefault && !w.archived) db.execSQL("UPDATE wallets SET is_default=(id=?)", arrayOf(id))
    db.defaultWalletId()
    id
}

/** Ví đã có giao dịch thì chỉ lưu trữ (ẩn, giữ lịch sử); ví trống thì xoá hẳn. Trả về true nếu xoá hẳn. */
suspend fun Repository.removeWallet(id: Long): Boolean = io {
    val used = db.rawQuery(
        "SELECT (SELECT COUNT(*) FROM transactions WHERE wallet_id=?) + (SELECT COUNT(*) FROM transfers WHERE from_wallet=? OR to_wallet=?)",
        arrayOf(id.toString(), id.toString(), id.toString())
    ).use { it.moveToFirst(); it.getLong(0) } > 0
    if (used) db.execSQL("UPDATE wallets SET archived=1, is_default=0 WHERE id=?", arrayOf(id))
    else db.delete("wallets", "id=?", arrayOf(id.toString()))
    db.delete("app_wallet", "wallet_id=?", arrayOf(id.toString()))
    db.defaultWalletId()
    !used
}

suspend fun Repository.transfer(from: Long, to: Long, amount: Long, note: String, at: Long = System.currentTimeMillis()): Long = io {
    require(from != to && amount > 0)
    db.insertOrThrow("transfers", null, ContentValues().apply {
        put("from_wallet", from); put("to_wallet", to); put("amount", amount); put("note", note.trim()); put("created_at", at)
    })
}

suspend fun Repository.deleteTransfer(id: Long) = io { db.delete("transfers", "id=?", arrayOf(id.toString())) }

/** Lịch sử của một ví (thu, chi, chuyển tiền), mới nhất trước. */
suspend fun Repository.walletEntries(walletId: Long, limit: Int = 200): List<WalletEntry> = io {
    val id = walletId.toString()
    val txs = db.rawQuery("SELECT * FROM transactions WHERE wallet_id=? ORDER BY created_at DESC, id DESC LIMIT $limit", arrayOf(id))
        .use { c -> buildList { while (c.moveToNext()) add(WalletEntry.Tx(c.toTx())) } }
    val moves = db.rawQuery("SELECT * FROM transfers WHERE from_wallet=? OR to_wallet=? ORDER BY created_at DESC LIMIT $limit", arrayOf(id, id))
        .use { c -> buildList { while (c.moveToNext()) { val t = c.toTransfer(); add(WalletEntry.Move(t, t.to == walletId)) } } }
    (txs + moves).sortedByDescending { it.at }.take(limit)
}

/** Ví đã gắn với app ngân hàng (nếu có). */
suspend fun Repository.walletForApp(pkg: String): Long? = io { db.walletForAppSync(pkg) }

internal fun SQLiteDatabase.walletForAppSync(pkg: String): Long? =
    rawQuery("SELECT a.wallet_id FROM app_wallet a JOIN wallets w ON w.id=a.wallet_id WHERE a.package=? AND w.archived=0", arrayOf(pkg))
        .use { if (it.moveToFirst()) it.getLong(0) else null }

suspend fun Repository.rememberAppWallet(pkg: String, walletId: Long) = io {
    db.insertWithOnConflict("app_wallet", null, ContentValues().apply { put("package", pkg); put("wallet_id", walletId) }, SQLiteDatabase.CONFLICT_REPLACE)
}

/** Tìm ví được nhắc tên trong câu nói (VD "chi 3000 từ ví tiền mặt"). */
fun findWalletMention(text: String, wallets: List<Wallet>): Wallet? {
    val s = " " + text.lowercase() + " "
    return wallets.filter { it.name.length >= 2 && s.contains(it.name.lowercase()) }.maxByOrNull { it.name.length }
}

/** Các app ngân hàng đã gắn với ví: package → ví. */
suspend fun Repository.appWallets(): List<Pair<String, Long>> = io {
    db.rawQuery("SELECT package, wallet_id FROM app_wallet ORDER BY package", null)
        .use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) } }
}

suspend fun Repository.forgetAppWallet(pkg: String) = io { db.delete("app_wallet", "package=?", arrayOf(pkg)) }

/** Đổi thứ tự hiển thị ví (danh sách id theo thứ tự mới). */
suspend fun Repository.reorderWallets(ids: List<Long>) = io {
    ids.forEachIndexed { i, id -> db.execSQL("UPDATE wallets SET sort=? WHERE id=?", arrayOf(i, id)) }
}
