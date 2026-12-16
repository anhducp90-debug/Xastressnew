package com.chitieu.app.data

import com.chitieu.app.t
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Sao lưu thành 1 file .zip: data.json (kỳ, giao dịch, sổ nợ, cài đặt) + thư mục bills/ (ảnh hóa đơn).
 * Mã PIN không được sao lưu.
 */
object Backup {
    private const val FORMAT = 1
    private const val MAX_ENTRY = 50L * 1024 * 1024

    data class Info(val createdAt: Long, val transactions: Int, val periods: Int, val images: Int)

    suspend fun export(context: Context, repo: Repository, uri: Uri): Info = withContext(Dispatchers.IO) {
        val data = repo.exportJson()
        val images = repo.billDir.listFiles()?.filter { it.isFile } ?: emptyList()
        val now = System.currentTimeMillis()
        val root = JSONObject()
            .put("app", "WIMM").put("format", FORMAT).put("createdAt", now).put("amountUnit", 100)
            .put("periods", data.getJSONArray("periods"))
            .put("transactions", data.getJSONArray("transactions"))
            .put("debts", data.getJSONArray("debts"))
            .put("debtPayments", data.getJSONArray("debtPayments"))
            .also { r -> data.keys().forEach { k -> if (k.startsWith("table_")) r.put(k, data.get(k)) } }
            .put("settings", JSONObject()
                .put("currency", AppSettings.currency.code)
                .put("autoAdd", AppSettings.autoAdd)
                .put("apps", JSONArray(AppSettings.monitoredApps.toList())))
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error(t("Không mở được file để ghi"))
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(root.toString().toByteArray())
            zip.closeEntry()
            images.forEach { f ->
                zip.putNextEntry(ZipEntry("bills/${f.name}"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        AppSettings.lastBackupAt = now
        Info(now, data.getJSONArray("transactions").length(), data.getJSONArray("periods").length(), images.size)
    }

    /** Đọc thông tin bản sao lưu (để hỏi xác nhận trước khi khôi phục). */
    suspend fun inspect(context: Context, uri: Uri): Info = withContext(Dispatchers.IO) {
        var root: JSONObject? = null
        var images = 0
        readZip(context, uri) { name, input ->
            when {
                name == "data.json" -> root = JSONObject(input.readLimited().decodeToString())
                safeImageName(name) != null -> images++
            }
        }
        val r = validate(root)
        Info(r.getLong("createdAt"), r.getJSONArray("transactions").length(), r.getJSONArray("periods").length(), images)
    }

    /** Thay toàn bộ dữ liệu hiện tại bằng bản sao lưu. */
    suspend fun restore(context: Context, repo: Repository, uri: Uri): Info = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var root: JSONObject? = null
            readZip(context, uri) { name, input ->
                if (name == "data.json") {
                    root = JSONObject(input.readLimited().decodeToString())
                } else {
                    safeImageName(name)?.let { File(staging, it).writeBytes(input.readLimited()) }
                }
            }
            val r = validate(root)
            // Ghi DB trước (có transaction); thành công mới thay ảnh.
            repo.importJson(r, repo.billDir)
            repo.billDir.listFiles()?.forEach { it.delete() }
            staging.listFiles()?.forEach { f -> f.copyTo(File(repo.billDir, f.name), overwrite = true) }
            r.optJSONObject("settings")?.let { s ->
                CURRENCIES.firstOrNull { it.code == s.optString("currency") }?.let { AppSettings.updateCurrency(it) }
                AppSettings.updateAutoAdd(s.optBoolean("autoAdd", false))
                s.optJSONArray("apps")?.let { a -> AppSettings.replaceMonitored((0 until a.length()).map { a.getString(it) }.toSet()) }
            }
            DataEvents.bump()
            Info(r.getLong("createdAt"), r.getJSONArray("transactions").length(), r.getJSONArray("periods").length(),
                staging.listFiles()?.size ?: 0)
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun validate(root: JSONObject?): JSONObject {
        val r = root ?: error(t("File không phải bản sao lưu WIMM (thiếu data.json)"))
        if (r.optString("app") != "WIMM") error(t("File không phải bản sao lưu WIMM"))
        if (r.optInt("format") > FORMAT) error(t("Bản sao lưu được tạo từ phiên bản WIMM mới hơn, hãy cập nhật app"))
        if (r.optInt("amountUnit", 100) != 100) error(t("Bản sao lưu không hợp lệ"))
        return r
    }

    /** Chỉ nhận "bills/<tên file>", chặn đường dẫn kiểu ../ */
    private fun safeImageName(entry: String): String? {
        if (!entry.startsWith("bills/")) return null
        val name = entry.removePrefix("bills/")
        if (name.isEmpty() || name.contains('/') || name.contains('\\') || name.startsWith(".")) return null
        return name
    }

    private fun readZip(context: Context, uri: Uri, onEntry: (String, ZipInputStream) -> Unit) {
        val input = context.contentResolver.openInputStream(uri) ?: error(t("Không mở được file"))
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (!e.isDirectory) onEntry(e.name, zip)
                zip.closeEntry()
            }
        }
    }

    private fun ZipInputStream.readLimited(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY) error(t("File trong bản sao lưu quá lớn"))
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
