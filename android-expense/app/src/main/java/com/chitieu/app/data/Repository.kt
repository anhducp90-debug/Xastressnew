package com.chitieu.app.data

import com.chitieu.app.t
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private class DbHelper(context: Context) : SQLiteOpenHelper(context, "chitieu.db", null, 8) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE periods(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                start_at INTEGER NOT NULL,
                end_at INTEGER,
                carry_in INTEGER NOT NULL DEFAULT 0,
                total_income INTEGER NOT NULL DEFAULT 0,
                total_expense INTEGER NOT NULL DEFAULT 0,
                balance INTEGER NOT NULL DEFAULT 0,
                carried_over INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE transactions(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                period_id INTEGER NOT NULL REFERENCES periods(id),
                type TEXT NOT NULL,
                amount INTEGER NOT NULL,
                note TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                image_path TEXT)"""
        )
        db.execSQL("CREATE INDEX idx_tx_period ON transactions(period_id)")
        createPending(db)
        createDebts(db)
        createV4(db)
        createV5(db)
        createV6(db)
        createWalletTables(db)
        createV8(db)
    }

    /** v6: liên kết thu/chi ↔ Sổ nợ (khoản vay gốc và từng lần trả). */
    private fun createV6(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE debts ADD COLUMN tx_id INTEGER")
        db.execSQL("ALTER TABLE debt_payments ADD COLUMN tx_id INTEGER")
    }

    /** v5: WIMM LIFE 3D — XP gắn với thú đồng hành, trang bị theo thú, nội thất trong phòng. */
    private fun createV5(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE reward_ledger ADD COLUMN pet_id TEXT")
        db.execSQL("CREATE TABLE pet_equipment(pet_id TEXT NOT NULL, slot TEXT NOT NULL, item_id TEXT NOT NULL, PRIMARY KEY(pet_id, slot))")
        db.execSQL("CREATE TABLE room_items(item_id TEXT PRIMARY KEY, placed_at INTEGER NOT NULL)")
    }

    private fun createDebts(db: SQLiteDatabase) {
        // direction: OWED_TO_ME (người khác nợ mình) | I_OWE (mình nợ người khác)
        db.execSQL(
            """CREATE TABLE debts(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                direction TEXT NOT NULL,
                person TEXT NOT NULL,
                amount INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                due_at INTEGER)"""
        )
        db.execSQL(
            """CREATE TABLE debt_payments(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                debt_id INTEGER NOT NULL REFERENCES debts(id),
                amount INTEGER NOT NULL,
                paid_at INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL("CREATE INDEX idx_payment_debt ON debt_payments(debt_id)")
    }

    /** v4: Ngân sách, Mục tiêu tiết kiệm và WIMM LIFE (bảng game tách biệt hoàn toàn với tài chính). */
    private fun createV4(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE budgets(id INTEGER PRIMARY KEY AUTOINCREMENT, monthly_amount INTEGER NOT NULL, set_at INTEGER NOT NULL)")
        db.execSQL(
            """CREATE TABLE goals(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, target INTEGER NOT NULL,
               created_at INTEGER NOT NULL, deadline INTEGER)"""
        )
        db.execSQL(
            """CREATE TABLE goal_contributions(id INTEGER PRIMARY KEY AUTOINCREMENT, goal_id INTEGER NOT NULL REFERENCES goals(id),
               amount INTEGER NOT NULL, at INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '')"""
        )
        // Sự kiện game: chỉ loại sự kiện, id tham chiếu và thời điểm (không lưu số tiền)
        db.execSQL("CREATE TABLE game_events(id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, ref INTEGER, at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX idx_game_events ON game_events(type, at)")
        // Sổ cái phần thưởng: key duy nhất -> không thể nhận trùng
        db.execSQL(
            """CREATE TABLE reward_ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, reward_key TEXT NOT NULL UNIQUE,
               xp INTEGER NOT NULL, gems INTEGER NOT NULL, reason TEXT NOT NULL, at INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE TABLE game_profile(k TEXT PRIMARY KEY, v TEXT NOT NULL)")
    }

    private fun createPending(db: SQLiteDatabase) {
        // Giao dịch phát hiện từ thông báo. status: 0 = chờ xác nhận, 1 = đã xử lý (giữ lại để chống trùng)
        db.execSQL(
            """CREATE TABLE pending(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                package TEXT NOT NULL,
                app_label TEXT NOT NULL,
                type TEXT NOT NULL,
                amount INTEGER NOT NULL,
                note TEXT NOT NULL,
                raw_text TEXT NOT NULL,
                posted_at INTEGER NOT NULL,
                status INTEGER NOT NULL DEFAULT 0)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // v2: số tiền lưu theo đơn vị 1/100 để hỗ trợ tiền tệ có phần lẻ (USD, EUR...)
            db.execSQL("UPDATE transactions SET amount = amount * 100")
            db.execSQL(
                "UPDATE periods SET carry_in = carry_in * 100, total_income = total_income * 100, " +
                    "total_expense = total_expense * 100, balance = balance * 100"
            )
            createPending(db)
        }
        if (oldVersion < 3) createDebts(db)
        if (oldVersion < 4) createV4(db)
        if (oldVersion < 5) createV5(db)
        if (oldVersion < 6) createV6(db)
        if (oldVersion < 7) createWalletTables(db)
        if (oldVersion < 8) createV8(db)
    }
}

/** Toàn bộ dữ liệu lưu cục bộ trên máy (SQLite + ảnh trong bộ nhớ riêng của app). */
class Repository(private val context: Context) {
    companion object {
        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository =
            instance ?: synchronized(this) {
                instance ?: Repository(context.applicationContext).also { instance = it }
            }
    }

    private val helper = DbHelper(context.applicationContext)
    internal val db get() = helper.writableDatabase

    val billDir: File get() = File(context.filesDir, "bills").apply { mkdirs() }

    suspend fun currentPeriod(): Period = io { ensureOpenPeriod() }

    /** Kỳ đang mở của ví (mặc định: ví mặc định); tạo mới nếu chưa có. */
    internal fun ensureOpenPeriod(walletId: Long = 0): Period {
        val id = db.openPeriodIdSync(db.resolveWallet(walletId))
        db.rawQuery("SELECT * FROM periods WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) return it.toPeriod()
        }
        error("period $id missing")
    }

    suspend fun period(id: Long): Period? = io {
        db.rawQuery("SELECT * FROM periods WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.toPeriod() else null
        }
    }

    suspend fun summary(period: Period): Summary = io { summaryOf(period) }

    internal fun summaryOf(period: Period): Summary {
        var income = 0L
        var expense = 0L
        db.rawQuery(
            "SELECT type, SUM(amount) FROM transactions WHERE period_id=? GROUP BY type",
            arrayOf(period.id.toString())
        ).use {
            while (it.moveToNext()) {
                when (it.getString(0)) {
                    TxType.INCOME.name -> income = it.getLong(1)
                    TxType.EXPENSE.name -> expense = it.getLong(1)
                }
            }
        }
        return Summary(period, income, expense, walletAdjust(period))
    }

    suspend fun transactions(periodId: Long): List<Transaction> = io {
        db.rawQuery(
            "SELECT * FROM transactions WHERE period_id=? ORDER BY created_at DESC, id DESC",
            arrayOf(periodId.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.toTx()) } }
    }

    suspend fun transaction(id: Long): Transaction? = io {
        db.rawQuery("SELECT * FROM transactions WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.toTx() else null
        }
    }

    suspend fun save(tx: Transaction): Long = io {
        val values = ContentValues().apply {
            put("period_id", tx.periodId)
            put("type", tx.type.name)
            put("amount", tx.amount)
            put("note", tx.note)
            put("created_at", tx.createdAt)
            put("image_path", tx.imagePath)
            put("wallet_id", db.resolveWallet(tx.walletId))
            put("period_id", periodForSave(tx))
        }
        if (tx.id == 0L) db.insert("transactions", null, values).also { id -> if (id > 0) onTransactionCreated?.invoke(id) }
        else {
            db.update("transactions", values, "id=?", arrayOf(tx.id.toString()))
            syncDebtFromTx(tx)
            tx.id
        }
    }

    /**
     * Lưu khoản thu/chi mới kèm cập nhật Sổ nợ trong cùng một transaction:
     * cho mượn (chi) / đi vay (thu) tạo khoản nợ mới; trả nợ ghi một lần trả.
     */
    suspend fun saveWithDebt(tx: Transaction, action: DebtAction): Long {
        if (action == DebtAction.None || tx.id != 0L) return save(tx)
        return saveLinked(tx, action)
    }

    private suspend fun saveLinked(tx: Transaction, action: DebtAction): Long = io {
        db.beginTransaction()
        val id: Long
        try {
            id = db.insertOrThrow("transactions", null, ContentValues().apply {
                put("period_id", tx.periodId); put("type", tx.type.name); put("amount", tx.amount)
                put("note", tx.note); put("created_at", tx.createdAt); put("image_path", tx.imagePath)
                put("wallet_id", db.resolveWallet(tx.walletId))
                put("period_id", periodForSave(tx))
            })
            linkDebt(id, tx.type, tx.amount, tx.note, tx.createdAt, action)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onTransactionCreated?.invoke(id)
        id
    }

    private fun linkDebt(txId: Long, type: TxType, amount: Long, note: String, at: Long, action: DebtAction) {
        when (action) {
            DebtAction.None -> Unit
            is DebtAction.NewDebt -> db.insertOrThrow("debts", null, ContentValues().apply {
                put("direction", DebtDetector.directionFor(type, repay = false).name)
                put("person", action.person.trim().ifBlank { note.trim().take(40).ifBlank { "?" } })
                put("amount", amount); put("note", note); put("created_at", at)
                if (action.dueAt == null) putNull("due_at") else put("due_at", action.dueAt)
                put("tx_id", txId)
            })
            is DebtAction.Repay -> db.insertOrThrow("debt_payments", null, ContentValues().apply {
                put("debt_id", action.debtId); put("amount", amount); put("paid_at", at); put("note", note); put("tx_id", txId)
            })
        }
    }

    /** Khoản thu/chi này đang gắn với khoản nợ nào (nếu có). */
    suspend fun debtLink(txId: Long): DebtLink? = io {
        db.rawQuery("SELECT id FROM debts WHERE tx_id=?", arrayOf(txId.toString())).use { c ->
            if (c.moveToFirst()) return@io debtSync(c.getLong(0))?.let { DebtLink(it, null) }
        }
        db.rawQuery("SELECT id, debt_id FROM debt_payments WHERE tx_id=?", arrayOf(txId.toString())).use { c ->
            if (c.moveToFirst()) return@io debtSync(c.getLong(1))?.let { DebtLink(it, c.getLong(0)) }
        }
        null
    }

    private fun debtSync(id: Long): Debt? = db.rawQuery(
        """SELECT d.*, COALESCE((SELECT SUM(amount) FROM debt_payments p WHERE p.debt_id=d.id),0) AS paid
           FROM debts d WHERE d.id=?""", arrayOf(id.toString())
    ).use { if (it.moveToFirst()) it.toDebt() else null }

    /** Sửa số tiền / ngày của khoản thu/chi đã gắn Sổ nợ thì khoản nợ hoặc lần trả tương ứng đổi theo. */
    private fun syncDebtFromTx(tx: Transaction) {
        db.update("debts", ContentValues().apply { put("amount", tx.amount); put("created_at", tx.createdAt) },
            "tx_id=?", arrayOf(tx.id.toString()))
        db.update("debt_payments", ContentValues().apply { put("amount", tx.amount); put("paid_at", tx.createdAt) },
            "tx_id=?", arrayOf(tx.id.toString()))
    }

    /** Xoá thu/chi: xoá luôn khoản nợ (nếu đây là khoản vay gốc) hoặc lần trả gắn với nó. */
    suspend fun delete(tx: Transaction) = io {
        db.beginTransaction()
        try {
            db.rawQuery("SELECT id FROM debts WHERE tx_id=?", arrayOf(tx.id.toString())).use { c ->
                while (c.moveToNext()) {
                    val debtId = c.getLong(0).toString()
                    // Các lần trả đã ghi thu/chi riêng vẫn giữ (chỉ bỏ liên kết)
                    db.delete("debt_payments", "debt_id=?", arrayOf(debtId))
                    db.delete("debts", "id=?", arrayOf(debtId))
                }
            }
            db.delete("debt_payments", "tx_id=?", arrayOf(tx.id.toString()))
            db.delete("transactions", "id=?", arrayOf(tx.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        tx.imagePath?.let { File(it).delete() }
    }

    /** Các khoản nợ chưa trả xong (dùng để gợi ý "trả nợ" khi ghi thu/chi). */
    suspend fun openDebts(): List<Debt> = io { openDebtsSync() }

    private fun openDebtsSync(): List<Debt> = db.rawQuery(
        """SELECT d.*, COALESCE((SELECT SUM(amount) FROM debt_payments p WHERE p.debt_id=d.id),0) AS paid FROM debts d""", null
    ).use { c -> buildList { while (c.moveToNext()) add(c.toDebt()) } }.filter { !it.settled }

    /**
     * Quyết toán kỳ hiện tại: chốt tổng thu/chi, đóng kỳ và mở kỳ mới.
     * [carryOver] = true: số dư (hoặc nợ nếu âm) được ghi sang kỳ sau.
     * [carryOver] = false: kỳ sau bắt đầu từ 0.
     */
    /** Quyết toán kỳ đang mở của một ví (0 = ví mặc định). */
    suspend fun settle(carryOver: Boolean, walletId: Long = 0): Summary = io {
        db.beginTransaction()
        try {
            val period = ensureOpenPeriod(walletId)
            val s = summaryOf(period)
            val now = System.currentTimeMillis()
            db.update("periods", ContentValues().apply {
                put("end_at", now)
                put("total_income", s.income)
                put("total_expense", s.expense)
                put("balance", s.balance)
                put("carried_over", if (carryOver) 1 else 0)
            }, "id=?", arrayOf(period.id.toString()))
            db.insert("periods", null, ContentValues().apply {
                put("start_at", now)
                put("carry_in", if (carryOver) s.balance else 0L)
                put("wallet_id", db.resolveWallet(period.walletId))
            })
            db.setTransactionSuccessful()
            s
        } finally {
            db.endTransaction()
        }
    }

    suspend fun closedPeriods(): List<Period> = io {
        db.rawQuery("SELECT * FROM periods WHERE end_at IS NOT NULL ORDER BY id DESC", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.toPeriod()) } }
    }

    // ---- Giao dịch phát hiện từ thông báo ----

    /**
     * Ghi nhận một giao dịch đọc được từ thông báo. Bỏ qua nếu trùng thông báo trong 30 phút.
     * [autoAdd] = true: thêm thẳng vào kỳ hiện tại; ngược lại chờ người dùng xác nhận.
     * Trả về true nếu có dữ liệu mới.
     */
    suspend fun ingest(
        pkg: String, label: String, parsed: NotificationParser.Result,
        rawText: String, postedAt: Long, autoAdd: Boolean,
    ): Boolean = io {
        // Giao dịch bằng đồng tiền khác đơn vị của app (VD thẻ quốc tế): giữ nguyên số, ghi rõ mã tiền tệ vào ghi chú
        val cur = parsed.currency
        val note = if (cur != null && cur != AppSettings.currency.code && !parsed.note.contains(cur, true)) "${parsed.note} ($cur)" else parsed.note
        db.rawQuery(
            "SELECT 1 FROM pending WHERE package=? AND raw_text=? AND posted_at>?",
            arrayOf(pkg, rawText, (postedAt - 30 * 60_000).toString())
        ).use { if (it.moveToFirst()) return@io false }
        db.delete("pending", "status=1 AND posted_at<?", arrayOf((postedAt - 7 * 86_400_000L).toString()))
        db.insert("pending", null, ContentValues().apply {
            put("package", pkg)
            put("app_label", label)
            put("type", parsed.type.name)
            put("amount", parsed.amount)
            put("note", note)
            put("raw_text", rawText)
            put("posted_at", postedAt)
            put("status", if (autoAdd) 1 else 0)
        })
        if (autoAdd) {
            val txId = db.insert("transactions", null, ContentValues().apply {
                put("period_id", db.openPeriodIdSync(db.walletForAppSync(pkg) ?: db.defaultWalletId()))
                put("type", parsed.type.name)
                put("amount", parsed.amount)
                put("note", note)
                put("created_at", postedAt)
                put("wallet_id", db.walletForAppSync(pkg) ?: db.defaultWalletId())
            })
            // Tự thêm: nhận luôn khoản vay / cho mượn / trả nợ vào Sổ nợ
            if (txId > 0) linkDebt(txId, parsed.type, parsed.amount, note, postedAt,
                DebtDetector.detect(parsed.type, parsed.amount, note, openDebtsSync(), strict = true))
        }
        true
    }

    suspend fun pendings(): List<Pending> = io {
        db.rawQuery("SELECT * FROM pending WHERE status=0 ORDER BY posted_at DESC", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.toPending()) } }
    }

    suspend fun pending(id: Long): Pending? = io {
        db.rawQuery("SELECT * FROM pending WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.toPending() else null
        }
    }

    /** Đánh dấu đã xử lý (đã thêm hoặc bỏ qua). */
    suspend fun resolvePending(id: Long) = io {
        db.update("pending", ContentValues().apply { put("status", 1) }, "id=?", arrayOf(id.toString()))
    }

    /** Bấm ✓ trên thẻ "Phát hiện từ thông báo": tự nhận khoản vay / cho mượn / trả nợ để cập nhật Sổ nợ. */
    suspend fun acceptPending(p: Pending) {
        saveWithDebt(
            Transaction(
                periodId = currentPeriod().id, type = p.type, amount = p.amount,
                note = p.note, createdAt = p.postedAt, walletId = walletForApp(p.packageName) ?: 0,
            ),
            DebtDetector.detect(p.type, p.amount, p.note, openDebts(), strict = true),
        )
        resolvePending(p.id)
    }

    // ---- Báo cáo theo thời gian (không phụ thuộc kỳ quyết toán) ----

    /** Giao dịch có thời điểm trong [from, to). */
    suspend fun transactionsBetween(from: Long, to: Long): List<Transaction> = io {
        db.rawQuery(
            "SELECT * FROM transactions WHERE created_at>=? AND created_at<? ORDER BY created_at DESC, id DESC",
            arrayOf(from.toString(), to.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.toTx()) } }
    }

    /** Tổng thu − tổng chi của mọi giao dịch trước thời điểm [to]. */
    suspend fun netBefore(to: Long): Long = io {
        db.rawQuery(
            "SELECT COALESCE(SUM(CASE WHEN type='INCOME' THEN amount ELSE -amount END),0) FROM transactions WHERE created_at<?",
            arrayOf(to.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
    }

    /** Thời điểm giao dịch đầu tiên (để biết có dữ liệu cũ hay không). */
    suspend fun firstTransactionAt(): Long? = io {
        db.rawQuery("SELECT MIN(created_at) FROM transactions", null).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    }

    // ---- Sổ nợ ----

    suspend fun debts(): List<Debt> = io {
        db.rawQuery(
            """SELECT d.*, COALESCE((SELECT SUM(amount) FROM debt_payments p WHERE p.debt_id=d.id),0) AS paid
               FROM debts d ORDER BY (d.due_at IS NULL), d.due_at, d.created_at DESC""", null
        ).use { c -> buildList { while (c.moveToNext()) add(c.toDebt()) } }
    }

    suspend fun debt(id: Long): Debt? = io {
        db.rawQuery(
            """SELECT d.*, COALESCE((SELECT SUM(amount) FROM debt_payments p WHERE p.debt_id=d.id),0) AS paid
               FROM debts d WHERE d.id=?""", arrayOf(id.toString())
        ).use { if (it.moveToFirst()) it.toDebt() else null }
    }

    suspend fun payments(debtId: Long): List<DebtPayment> = io {
        db.rawQuery("SELECT * FROM debt_payments WHERE debt_id=? ORDER BY paid_at DESC, id DESC", arrayOf(debtId.toString()))
            .use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        DebtPayment(
                            c.getLong(c.getColumnIndexOrThrow("id")), c.getLong(c.getColumnIndexOrThrow("debt_id")),
                            c.getLong(c.getColumnIndexOrThrow("amount")), c.getLong(c.getColumnIndexOrThrow("paid_at")),
                            c.getString(c.getColumnIndexOrThrow("note")),
                        )
                    )
                }
            }
    }

    /**
     * Lưu khoản nợ. [recordTransaction] = true (chỉ khi tạo mới): ghi luôn vào thu/chi của kỳ hiện tại
     * (cho mượn = chi, đi vay = thu).
     */
    suspend fun saveDebt(d: Debt, recordTransaction: Boolean = false): Long = io {
        val v = ContentValues().apply {
            put("direction", d.direction.name); put("person", d.person); put("amount", d.amount)
            put("note", d.note); put("created_at", d.createdAt)
            if (d.dueAt == null) putNull("due_at") else put("due_at", d.dueAt)
        }
        if (d.id == 0L) {
            db.beginTransaction()
            try {
                val id = db.insertOrThrow("debts", null, v)
                if (recordTransaction) {
                    val txId = insertTx(
                        if (d.direction == DebtDirection.OWED_TO_ME) TxType.EXPENSE else TxType.INCOME,
                        d.amount,
                        (if (d.direction == DebtDirection.OWED_TO_ME) t("Cho {0} mượn", d.person) else t("Vay {0}", d.person)) +
                            d.note.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                        d.createdAt,
                    )
                    db.update("debts", ContentValues().apply { put("tx_id", txId) }, "id=?", arrayOf(id.toString()))
                }
                db.setTransactionSuccessful()
                id
            } finally {
                db.endTransaction()
            }
        } else {
            db.update("debts", v, "id=?", arrayOf(d.id.toString()))
            // Khoản vay gốc đã ghi thu/chi: sửa số tiền thì khoản thu/chi đổi theo
            db.execSQL("UPDATE transactions SET amount=? WHERE id=(SELECT tx_id FROM debts WHERE id=?)", arrayOf(d.amount, d.id))
            d.id
        }
    }

    suspend fun deleteDebt(id: Long) = io {
        db.delete("debt_payments", "debt_id=?", arrayOf(id.toString()))
        db.delete("debts", "id=?", arrayOf(id.toString()))
    }

    /**
     * Ghi nhận một lần trả nợ. [recordTransaction] = true: ghi vào kỳ hiện tại
     * (họ trả mình = thu, mình trả họ = chi).
     */
    suspend fun addPayment(debt: Debt, amount: Long, paidAt: Long, note: String, recordTransaction: Boolean) = io {
        db.beginTransaction()
        try {
            val payId = db.insertOrThrow("debt_payments", null, ContentValues().apply {
                put("debt_id", debt.id); put("amount", amount); put("paid_at", paidAt); put("note", note)
            })
            if (recordTransaction) {
                val txId = insertTx(
                    if (debt.direction == DebtDirection.OWED_TO_ME) TxType.INCOME else TxType.EXPENSE,
                    amount,
                    (if (debt.direction == DebtDirection.OWED_TO_ME) t("{0} trả nợ", debt.person) else t("Trả nợ {0}", debt.person)) +
                        note.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                    paidAt,
                )
                db.update("debt_payments", ContentValues().apply { put("tx_id", txId) }, "id=?", arrayOf(payId.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun deletePayment(id: Long) = io {
        db.delete("debt_payments", "id=?", arrayOf(id.toString()))
    }

    private fun insertTx(type: TxType, amount: Long, note: String, at: Long): Long =
        db.insertOrThrow("transactions", null, ContentValues().apply {
            put("period_id", ensureOpenPeriod().id); put("type", type.name); put("amount", amount)
            put("note", note); put("created_at", at); put("wallet_id", db.defaultWalletId())
        })

    private fun Cursor.toDebt() = Debt(
        id = getLong(getColumnIndexOrThrow("id")),
        direction = DebtDirection.valueOf(getString(getColumnIndexOrThrow("direction"))),
        person = getString(getColumnIndexOrThrow("person")),
        amount = getLong(getColumnIndexOrThrow("amount")),
        note = getString(getColumnIndexOrThrow("note")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        dueAt = getColumnIndexOrThrow("due_at").let { if (isNull(it)) null else getLong(it) },
        paid = getColumnIndex("paid").let { if (it < 0) 0L else getLong(it) },
    )

    // ---- Sao lưu / khôi phục ----

    /** Toàn bộ kỳ và giao dịch dưới dạng JSON. Ảnh chỉ ghi tên file (file ảnh được đóng gói riêng). */
    suspend fun exportJson(): JSONObject = io {
        val periods = JSONArray()
        db.rawQuery("SELECT * FROM periods ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                val p = c.toPeriod()
                periods.put(JSONObject().apply {
                    put("id", p.id); put("startAt", p.startAt); put("endAt", p.endAt ?: JSONObject.NULL)
                    put("carryIn", p.carryIn); put("totalIncome", p.totalIncome); put("totalExpense", p.totalExpense)
                    put("balance", p.balance); put("carriedOver", p.carriedOver); put("walletId", p.walletId)
                })
            }
        }
        val txs = JSONArray()
        db.rawQuery("SELECT * FROM transactions ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                val t = c.toTx()
                txs.put(JSONObject().apply {
                    put("id", t.id); put("periodId", t.periodId); put("type", t.type.name); put("amount", t.amount)
                    put("note", t.note); put("createdAt", t.createdAt); put("walletId", t.walletId)
                    put("image", t.imagePath?.let { File(it).name } ?: JSONObject.NULL)
                })
            }
        }
        val debts = JSONArray()
        db.rawQuery("SELECT * FROM debts ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                val d = c.toDebt()
                debts.put(JSONObject().apply {
                    put("id", d.id); put("direction", d.direction.name); put("person", d.person); put("amount", d.amount)
                    put("note", d.note); put("createdAt", d.createdAt); put("dueAt", d.dueAt ?: JSONObject.NULL)
                    put("txId", c.getColumnIndexOrThrow("tx_id").let { if (c.isNull(it)) JSONObject.NULL else c.getLong(it) })
                })
            }
        }
        val pays = JSONArray()
        db.rawQuery("SELECT * FROM debt_payments ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                pays.put(JSONObject().apply {
                    put("id", c.getLong(c.getColumnIndexOrThrow("id"))); put("debtId", c.getLong(c.getColumnIndexOrThrow("debt_id")))
                    put("amount", c.getLong(c.getColumnIndexOrThrow("amount"))); put("paidAt", c.getLong(c.getColumnIndexOrThrow("paid_at")))
                    put("note", c.getString(c.getColumnIndexOrThrow("note")))
                    put("txId", c.getColumnIndexOrThrow("tx_id").let { if (c.isNull(it)) JSONObject.NULL else c.getLong(it) })
                })
            }
        }
        val wallets = JSONArray()
        db.rawQuery("SELECT * FROM wallets ORDER BY id", null).use { c ->
            while (c.moveToNext()) { val w = c.toWallet(); wallets.put(JSONObject().apply {
                put("id", w.id); put("name", w.name); put("icon", w.icon); put("color", w.color); put("initial", w.initial)
                put("isDefault", w.isDefault); put("archived", w.archived); put("sort", w.sort) }) }
        }
        val transfers = JSONArray()
        db.rawQuery("SELECT * FROM transfers ORDER BY id", null).use { c ->
            while (c.moveToNext()) { val t = c.toTransfer(); transfers.put(JSONObject().apply {
                put("id", t.id); put("from", t.from); put("to", t.to); put("amount", t.amount); put("note", t.note); put("createdAt", t.createdAt) }) }
        }
        val appWallets = JSONArray()
        db.rawQuery("SELECT * FROM app_wallet", null).use { c -> while (c.moveToNext()) appWallets.put(JSONObject().put("package", c.getString(0)).put("walletId", c.getLong(1))) }
        JSONObject().put("periods", periods).put("transactions", txs).put("debts", debts).put("debtPayments", pays)
            .put("wallets", wallets).put("transfers", transfers).put("appWallets", appWallets)
            .also { root -> extraTables.forEach { root.put("table_$it", dumpTable(it)) } }
    }

    /**
     * Thay toàn bộ kỳ và giao dịch bằng dữ liệu sao lưu, trong một transaction:
     * lỗi giữa chừng thì dữ liệu cũ được giữ nguyên.
     * [imageDir] là thư mục chứa ảnh sẽ được dùng (đường dẫn ảnh = imageDir/tên file).
     */
    suspend fun importJson(data: JSONObject, imageDir: File) = io {
        val periods = data.getJSONArray("periods")
        val txs = data.getJSONArray("transactions")
        db.beginTransaction()
        try {
            db.delete("transactions", null, null)
            db.delete("periods", null, null)
            db.delete("debt_payments", null, null)
            db.delete("debts", null, null)
            db.delete("pending", "status=0", null)
            db.delete("transfers", null, null)
            db.delete("app_wallet", null, null)
            db.delete("wallets", null, null)
            val wallets = data.optJSONArray("wallets") ?: JSONArray()
            for (i in 0 until wallets.length()) {
                val w = wallets.getJSONObject(i)
                db.insertOrThrow("wallets", null, ContentValues().apply {
                    put("id", w.getLong("id")); put("name", w.getString("name")); put("icon", w.optString("icon", "wallet"))
                    put("color", w.optLong("color", 0xFF16845D)); put("initial", w.optLong("initial")); put("is_default", if (w.optBoolean("isDefault")) 1 else 0)
                    put("archived", if (w.optBoolean("archived")) 1 else 0); put("sort", w.optInt("sort")); put("created_at", System.currentTimeMillis())
                })
            }
            // bản sao lưu cũ (chưa có ví): tạo "Ví chính" id 1 cho mọi giao dịch
            if (wallets.length() == 0) db.insertOrThrow("wallets", null, ContentValues().apply {
                put("id", 1); put("name", com.chitieu.app.t("Ví chính")); put("icon", "wallet"); put("color", 0xFF16845D); put("is_default", 1); put("created_at", System.currentTimeMillis())
            })
            for (i in 0 until periods.length()) {
                val p = periods.getJSONObject(i)
                db.insertOrThrow("periods", null, ContentValues().apply {
                    put("id", p.getLong("id")); put("start_at", p.getLong("startAt"))
                    if (p.isNull("endAt")) putNull("end_at") else put("end_at", p.getLong("endAt"))
                    put("carry_in", p.getLong("carryIn")); put("total_income", p.getLong("totalIncome"))
                    put("total_expense", p.getLong("totalExpense")); put("balance", p.getLong("balance"))
                    put("carried_over", if (p.getBoolean("carriedOver")) 1 else 0)
                    put("wallet_id", p.optLong("walletId", 0))
                })
            }
            for (i in 0 until txs.length()) {
                val t = txs.getJSONObject(i)
                db.insertOrThrow("transactions", null, ContentValues().apply {
                    put("id", t.getLong("id")); put("period_id", t.getLong("periodId"))
                    put("type", TxType.valueOf(t.getString("type")).name); put("amount", t.getLong("amount"))
                    put("note", t.getString("note")); put("created_at", t.getLong("createdAt"))
                    put("wallet_id", t.optLong("walletId", 1).let { if (it <= 0) 1 else it })
                    if (t.isNull("image")) putNull("image_path")
                    else put("image_path", File(imageDir, File(t.getString("image")).name).absolutePath)
                })
            }
            val debts = data.optJSONArray("debts") ?: JSONArray()
            for (i in 0 until debts.length()) {
                val d = debts.getJSONObject(i)
                db.insertOrThrow("debts", null, ContentValues().apply {
                    put("id", d.getLong("id")); put("direction", DebtDirection.valueOf(d.getString("direction")).name)
                    put("person", d.getString("person")); put("amount", d.getLong("amount")); put("note", d.optString("note"))
                    put("created_at", d.getLong("createdAt"))
                    if (d.isNull("dueAt")) putNull("due_at") else put("due_at", d.getLong("dueAt"))
                    if (d.has("txId") && !d.isNull("txId")) put("tx_id", d.getLong("txId"))
                })
            }
            extraTables.forEach { restoreTable(it, data.optJSONArray("table_$it")) }
            val pays = data.optJSONArray("debtPayments") ?: JSONArray()
            for (i in 0 until pays.length()) {
                val p = pays.getJSONObject(i)
                db.insertOrThrow("debt_payments", null, ContentValues().apply {
                    put("id", p.getLong("id")); put("debt_id", p.getLong("debtId")); put("amount", p.getLong("amount"))
                    put("paid_at", p.getLong("paidAt")); put("note", p.optString("note"))
                    if (p.has("txId") && !p.isNull("txId")) put("tx_id", p.getLong("txId"))
                })
            }
            val transfers = data.optJSONArray("transfers") ?: JSONArray()
            for (i in 0 until transfers.length()) {
                val t = transfers.getJSONObject(i)
                db.insertOrThrow("transfers", null, ContentValues().apply {
                    put("id", t.getLong("id")); put("from_wallet", t.getLong("from")); put("to_wallet", t.getLong("to"))
                    put("amount", t.getLong("amount")); put("note", t.optString("note")); put("created_at", t.getLong("createdAt"))
                })
            }
            val apps = data.optJSONArray("appWallets") ?: JSONArray()
            for (i in 0 until apps.length()) {
                val a = apps.getJSONObject(i)
                db.insertWithOnConflict("app_wallet", null, ContentValues().apply { put("package", a.getString("package")); put("wallet_id", a.getLong("walletId")) }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.normalizePeriods()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.toPending() = Pending(
        id = getLong(getColumnIndexOrThrow("id")),
        packageName = getString(getColumnIndexOrThrow("package")),
        appLabel = getString(getColumnIndexOrThrow("app_label")),
        type = TxType.valueOf(getString(getColumnIndexOrThrow("type"))),
        amount = getLong(getColumnIndexOrThrow("amount")),
        note = getString(getColumnIndexOrThrow("note")),
        rawText = getString(getColumnIndexOrThrow("raw_text")),
        postedAt = getLong(getColumnIndexOrThrow("posted_at")),
    )

    private fun Cursor.toPeriod() = Period(
        id = getLong(getColumnIndexOrThrow("id")),
        startAt = getLong(getColumnIndexOrThrow("start_at")),
        endAt = getColumnIndexOrThrow("end_at").let { if (isNull(it)) null else getLong(it) },
        carryIn = getLong(getColumnIndexOrThrow("carry_in")),
        totalIncome = getLong(getColumnIndexOrThrow("total_income")),
        totalExpense = getLong(getColumnIndexOrThrow("total_expense")),
        balance = getLong(getColumnIndexOrThrow("balance")),
        carriedOver = getInt(getColumnIndexOrThrow("carried_over")) == 1,
        walletId = getColumnIndex("wallet_id").let { if (it < 0) 0L else getLong(it) },
    )


    /** Khoản mới / đổi ví → kỳ đang mở của ví đó; sửa trong cùng ví → giữ kỳ cũ. */
    private fun periodForSave(tx: Transaction): Long {
        val w = db.resolveWallet(tx.walletId)
        if (tx.id != 0L) db.rawQuery("SELECT wallet_id, period_id FROM transactions WHERE id=?", arrayOf(tx.id.toString())).use {
            if (it.moveToFirst() && it.getLong(0) == w) return it.getLong(1)
        }
        return db.openPeriodIdSync(w)
    }

    /** Chuyển ví trong kỳ (vào − ra) + số dư ban đầu nếu đây là kỳ đầu tiên của ví. */
    private fun walletAdjust(p: Period): Long {
        val w = db.resolveWallet(p.walletId).toString()
        val first = db.rawQuery("SELECT MIN(id) FROM periods WHERE wallet_id=?", arrayOf(w)).use { it.moveToFirst() && it.getLong(0) == p.id }
        val from = if (first) Long.MIN_VALUE else p.startAt
        val to = p.endAt ?: Long.MAX_VALUE
        fun sum(col: String) = db.rawQuery(
            "SELECT COALESCE(SUM(amount),0) FROM transfers WHERE $col=? AND created_at>=? AND created_at<?",
            arrayOf(w, from.toString(), to.toString()),
        ).use { it.moveToFirst(); it.getLong(0) }
        val initial = if (first) db.rawQuery("SELECT initial FROM wallets WHERE id=?", arrayOf(w)).use { if (it.moveToFirst()) it.getLong(0) else 0L } else 0L
        return sum("to_wallet") - sum("from_wallet") + initial
    }

    internal suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    /** Được gọi khi người dùng tự tạo giao dịch (để WIMM LIFE ghi nhận thói quen). */
    var onTransactionCreated: ((Long) -> Unit)? = { id -> recordEventSync(GameEvent.TX_CREATED, id, System.currentTimeMillis()) }

    /** Các bảng mới (v4) được sao lưu nguyên dạng. */
    private val extraTables = listOf("budgets", "goals", "goal_contributions", "game_events", "reward_ledger", "game_profile", "pet_equipment", "room_items")

    private fun dumpTable(name: String): JSONArray = JSONArray().also { arr ->
        db.rawQuery("SELECT * FROM $name", null).use { c ->
            while (c.moveToNext()) {
                val o = JSONObject()
                for (i in 0 until c.columnCount) {
                    when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> o.put(c.getColumnName(i), JSONObject.NULL)
                        Cursor.FIELD_TYPE_INTEGER -> o.put(c.getColumnName(i), c.getLong(i))
                        else -> o.put(c.getColumnName(i), c.getString(i))
                    }
                }
                arr.put(o)
            }
        }
    }

    private fun restoreTable(name: String, arr: JSONArray?) {
        db.delete(name, null, null)
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val v = ContentValues()
            o.keys().forEach { k ->
                when (val x = o.get(k)) {
                    JSONObject.NULL -> v.putNull(k)
                    is Number -> v.put(k, x.toLong())
                    else -> v.put(k, x.toString())
                }
            }
            db.insertOrThrow(name, null, v)
        }
    }
}

internal fun Cursor.toTx() = Transaction(
    id = getLong(getColumnIndexOrThrow("id")),
    periodId = getLong(getColumnIndexOrThrow("period_id")),
    type = TxType.valueOf(getString(getColumnIndexOrThrow("type"))),
    amount = getLong(getColumnIndexOrThrow("amount")),
    note = getString(getColumnIndexOrThrow("note")),
    createdAt = getLong(getColumnIndexOrThrow("created_at")),
    imagePath = getColumnIndexOrThrow("image_path").let { if (isNull(it)) null else getString(it) },
    walletId = getColumnIndex("wallet_id").let { if (it < 0) 0L else getLong(it) },
)
