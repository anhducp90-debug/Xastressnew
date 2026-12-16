package com.chitieu.app.notify

import com.chitieu.app.t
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
    suspend fun import(context: Context, text: String, source: String = t("Chia sẻ")): String {
        val raw = text.trim()
        if (raw.isEmpty()) return t("Không có nội dung để nhận diện")
        val parsed = NotificationParser.parse("", raw) ?: return t("Không nhận diện được giao dịch trong nội dung này")
        val added = Repository.get(context).ingest(
            pkg = "share", label = source, parsed = parsed, rawText = raw,
            postedAt = System.currentTimeMillis(), autoAdd = AppSettings.autoAdd,
        )
        if (!added) return t("Nội dung này vừa được thêm rồi")
        DataEvents.bump()
        val income = parsed.type.name == "INCOME"
        return when {
            AppSettings.autoAdd && income -> t("Đã thêm khoản thu: {0}", parsed.note)
            AppSettings.autoAdd -> t("Đã thêm khoản chi: {0}", parsed.note)
            income -> t("Đã nhận diện khoản thu — xác nhận trên Trang chủ")
            else -> t("Đã nhận diện khoản chi — xác nhận trên Trang chủ")
        }
    }
}
