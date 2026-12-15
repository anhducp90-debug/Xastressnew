package com.chitieu.app.data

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

private class DbHelper(context: Context) : SQLiteOpenHelper(context, "chitieu.db", null, 2) {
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
    private val db get() = helper.writableDatabase

    val billDir: File get() = File(context.filesDir, "bills").apply { mkdirs() }

    suspend fun currentPeriod(): Period = io { ensureOpenPeriod() }

    private fun ensureOpenPeriod(): Period {
        db.rawQuery("SELECT * FROM periods WHERE end_at IS NULL ORDER BY id DESC LIMIT 1", null).use {
            if (it.moveToFirst()) return it.toPeriod()
        }
        val id = db.insert("periods", null, ContentValues().apply {
            put("start_at", System.currentTimeMillis())
            put("carry_in", 0L)
        })
        return Period(id, System.currentTimeMillis(), null, 0)
    }

    suspend fun period(id: Long): Period? = io {
        db.rawQuery("SELECT * FROM periods WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.toPeriod() else null
        }
    }

    suspend fun summary(period: Period): Summary = io { summaryOf(period) }

    private fun summaryOf(period: Period): Summary {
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
        return Summary(period, income, expense)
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
        }
        if (tx.id == 0L) db.insert("transactions", null, values)
        else {
            db.update("transactions", values, "id=?", arrayOf(tx.id.toString()))
            tx.id
        }
    }

    suspend fun delete(tx: Transaction) = io {
        db.delete("transactions", "id=?", arrayOf(tx.id.toString()))
        tx.imagePath?.let { File(it).delete() }
    }

    /**
     * Quyết toán kỳ hiện tại: chốt tổng thu/chi, đóng kỳ và mở kỳ mới.
     * [carryOver] = true: số dư (hoặc nợ nếu âm) được ghi sang kỳ sau.
     * [carryOver] = false: kỳ sau bắt đầu từ 0.
     */
    suspend fun settle(carryOver: Boolean): Summary = io {
        db.beginTransaction()
        try {
            val period = ensureOpenPeriod()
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
            put("note", parsed.note)
            put("raw_text", rawText)
            put("posted_at", postedAt)
            put("status", if (autoAdd) 1 else 0)
        })
        if (autoAdd) {
            db.insert("transactions", null, ContentValues().apply {
                put("period_id", ensureOpenPeriod().id)
                put("type", parsed.type.name)
                put("amount", parsed.amount)
                put("note", parsed.note)
                put("created_at", postedAt)
            })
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

    suspend fun acceptPending(p: Pending) {
        save(
            Transaction(
                periodId = currentPeriod().id, type = p.type, amount = p.amount,
                note = p.note, createdAt = p.postedAt,
            )
        )
        resolvePending(p.id)
    }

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
                    put("balance", p.balance); put("carriedOver", p.carriedOver)
                })
            }
        }
        val txs = JSONArray()
        db.rawQuery("SELECT * FROM transactions ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                val t = c.toTx()
                txs.put(JSONObject().apply {
                    put("id", t.id); put("periodId", t.periodId); put("type", t.type.name); put("amount", t.amount)
                    put("note", t.note); put("createdAt", t.createdAt)
                    put("image", t.imagePath?.let { File(it).name } ?: JSONObject.NULL)
                })
            }
        }
        JSONObject().put("periods", periods).put("transactions", txs)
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
            db.delete("pending", "status=0", null)
            for (i in 0 until periods.length()) {
                val p = periods.getJSONObject(i)
                db.insertOrThrow("periods", null, ContentValues().apply {
                    put("id", p.getLong("id")); put("start_at", p.getLong("startAt"))
                    if (p.isNull("endAt")) putNull("end_at") else put("end_at", p.getLong("endAt"))
                    put("carry_in", p.getLong("carryIn")); put("total_income", p.getLong("totalIncome"))
                    put("total_expense", p.getLong("totalExpense")); put("balance", p.getLong("balance"))
                    put("carried_over", if (p.getBoolean("carriedOver")) 1 else 0)
                })
            }
            for (i in 0 until txs.length()) {
                val t = txs.getJSONObject(i)
                db.insertOrThrow("transactions", null, ContentValues().apply {
                    put("id", t.getLong("id")); put("period_id", t.getLong("periodId"))
                    put("type", TxType.valueOf(t.getString("type")).name); put("amount", t.getLong("amount"))
                    put("note", t.getString("note")); put("created_at", t.getLong("createdAt"))
                    if (t.isNull("image")) putNull("image_path")
                    else put("image_path", File(imageDir, File(t.getString("image")).name).absolutePath)
                })
            }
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
    )

    private fun Cursor.toTx() = Transaction(
        id = getLong(getColumnIndexOrThrow("id")),
        periodId = getLong(getColumnIndexOrThrow("period_id")),
        type = TxType.valueOf(getString(getColumnIndexOrThrow("type"))),
        amount = getLong(getColumnIndexOrThrow("amount")),
        note = getString(getColumnIndexOrThrow("note")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        imagePath = getColumnIndexOrThrow("image_path").let { if (isNull(it)) null else getString(it) },
    )

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}
