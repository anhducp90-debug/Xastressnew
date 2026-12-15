package com.chitieu.app.notify

import android.content.Context
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.NotificationParser
import com.chitieu.app.data.Repository

/**
 * Nhận diện giao dịch từ văn bản người dùng tự chia sẻ hoặc dán vào (tin nhắn SMS ngân hàng…).
 * Không cần quyền đọc thông báo hay đọc SMS. Kết quả vào danh sách "chờ xác nhận" trên Trang chủ.
 */
object TextImport {
    suspend fun import(context: Context, text: String, source: String = "Chia sẻ"): String {
        val raw = text.trim()
        if (raw.isEmpty()) return "Không có nội dung để nhận diện"
        val parsed = NotificationParser.parse("", raw) ?: return "Không nhận diện được giao dịch trong nội dung này"
        val added = Repository.get(context).ingest(
            pkg = "share", label = source, parsed = parsed, rawText = raw,
            postedAt = System.currentTimeMillis(), autoAdd = AppSettings.autoAdd,
        )
        if (!added) return "Nội dung này vừa được thêm rồi"
        DataEvents.bump()
        val kind = if (parsed.type.name == "INCOME") "thu" else "chi"
        return if (AppSettings.autoAdd) "Đã thêm khoản $kind: ${parsed.note}"
        else "Đã nhận diện khoản $kind — xác nhận trên Trang chủ"
    }
}
