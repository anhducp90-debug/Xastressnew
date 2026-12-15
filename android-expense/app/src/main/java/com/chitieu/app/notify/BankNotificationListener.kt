package com.chitieu.app.notify

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.NotificationParser
import com.chitieu.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Đọc thông báo của các app người dùng đã chọn (ngân hàng, ví, tin nhắn).
 * Nội dung chỉ xử lý trên máy: app không có quyền Internet.
 */
class BankNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName || pkg !in AppSettings.monitoredApps) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (
            ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
                ?: ex.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString().orEmpty()
        val parsed = NotificationParser.parse(title, text) ?: return
        val label = appLabel(this, pkg)
        val autoAdd = AppSettings.autoAdd
        scope.launch {
            val added = Repository.get(applicationContext).ingest(
                pkg, label, parsed, rawText = "$title\n$text", postedAt = sbn.postTime, autoAdd = autoAdd,
            )
            if (added) DataEvents.bump()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, BankNotificationListener::class.java)

        fun appLabel(context: Context, pkg: String): String = try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            pkg
        }
    }
}
