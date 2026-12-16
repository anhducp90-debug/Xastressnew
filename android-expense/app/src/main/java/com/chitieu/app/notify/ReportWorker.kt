package com.chitieu.app.notify

import com.chitieu.app.t
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.chitieu.app.MainActivity
import com.chitieu.app.R
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.Life
import com.chitieu.app.data.MissionStatus
import com.chitieu.app.data.Repository
import com.chitieu.app.data.missionFacts
import com.chitieu.app.ui.ReportBuilder
import com.chitieu.app.ui.ReportKind
import com.chitieu.app.ui.ReportRange
import com.chitieu.app.ui.money
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Chạy mỗi tối lúc 20:00:
 * - Chủ nhật: gửi tổng kết tuần "Tiền đi đâu mất rồi?"
 * - Ngày cuối tháng: gửi tổng kết tháng
 * - Nhắc các khoản nợ đến hạn hôm nay/ngày mai hoặc đã quá hạn
 * Sau mỗi lần chạy tự hẹn lần tiếp theo.
 */
class ReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        try {
            if (AppSettings.autoReport) {
                val now = System.currentTimeMillis()
                val repo = Repository.get(ctx)
                val cal = Calendar.getInstance()
                if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                    notifyReport(ctx, repo, ReportRange.ofTime(ReportKind.WEEK, now), ID_WEEK)
                }
                if (cal.get(Calendar.DAY_OF_MONTH) == cal.getActualMaximum(Calendar.DAY_OF_MONTH)) {
                    notifyReport(ctx, repo, ReportRange.ofTime(ReportKind.MONTH, now), ID_MONTH)
                }
                notifyDebts(ctx, repo, now)
            }
            if (AppSettings.lifeEnabled && AppSettings.gameNotifications) {
                val repo = Repository.get(ctx)
                val f = repo.missionFacts()
                val ready = Life.evaluate(f, com.chitieu.app.life.Catalog.get(ctx)).count { it.status == MissionStatus.COMPLETED }
                if (ready > 0) post(ctx, ID_GAME, t("Wimmi có phần thưởng cho bạn"), t("{0} phần thưởng đang chờ nhận.", ready), "missions")
            }
        } finally {
            // Nối lần chạy tới sau lần này (không huỷ chính worker đang chạy)
            schedule(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }

    private suspend fun notifyReport(ctx: Context, repo: Repository, range: ReportRange, id: Int) {
        val r = ReportBuilder.load(repo, range)
        if (r.transactionCount == 0) return
        val week = range.kind == ReportKind.WEEK
        val title = if (week) t("Tổng kết tuần · Tiền đi đâu mất rồi?") else t("Tổng kết tháng · Tiền đi đâu mất rồi?")
        val top = r.byCategory.firstOrNull()?.let { t("Chi nhiều nhất: {0} {1}.", it.category.label, money(it.amount)) } ?: ""
        val text = t("Thu {0} · Chi {1}.", money(r.income), money(r.expense)) + " " + top
        post(ctx, id, title, text, if (week) "week" else "month")
    }

    private suspend fun notifyDebts(ctx: Context, repo: Repository, now: Long) {
        val tomorrowEnd = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
        }.timeInMillis
        val due = repo.debts().filter { !it.settled && it.dueAt != null && it.dueAt <= tomorrowEnd }
        if (due.isEmpty()) return
        val overdue = due.count { it.dueAt!! < now }
        val names = due.take(3).joinToString(", ") { it.person }
        post(
            ctx, ID_DEBT,
            if (overdue > 0) t("Có {0} khoản nợ quá hạn", overdue) else t("Khoản nợ sắp đến hạn"),
            t("{0} khoản: {1}. Chạm để xem Sổ nợ.", due.size, names),
            "debts",
        )
    }

    private fun post(ctx: Context, id: Int, title: String, text: String, open: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(ctx)
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN, open)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Màn hình khoá chỉ hiện nội dung chung, không lộ số tiền.
        val public = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("WIMM")
            .setContentText(t("Bạn có thông báo mới"))
            .build()
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF0E4A37.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val CHANNEL = "reports"
        private const val WORK = "daily_report"
        private const val ID_WEEK = 101
        private const val ID_MONTH = 102
        private const val ID_DEBT = 103
        private const val ID_GAME = 104

        fun ensureChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, t("Tổng kết & nhắc nợ"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = t("Tổng kết cuối tuần, cuối tháng và nhắc hạn trả nợ")
                    }
                )
            }
        }

        /** Hẹn lần chạy tiếp theo lúc 20:00 (hôm nay nếu chưa tới, không thì ngày mai). */
        fun schedule(ctx: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val next = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 20); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis() + 60_000) add(Calendar.DAY_OF_MONTH, 1)
            }.timeInMillis
            val req = OneTimeWorkRequestBuilder<ReportWorker>()
                .setInitialDelay(next - System.currentTimeMillis(), TimeUnit.MILLISECONDS)
                .build()
            try {
                WorkManager.getInstance(ctx).enqueueUniqueWork(WORK, policy, req)
            } catch (_: IllegalStateException) {
                // WorkManager chưa khởi tạo (ví dụ khi chạy test)
            }
        }
    }
}
