package com.chitieu.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.chitieu.app.data.Repository
import com.chitieu.app.data.TxType
import com.chitieu.app.ui.AppLock
import com.chitieu.app.ui.AppTheme
import com.chitieu.app.ui.BottomNav
import com.chitieu.app.ui.DashboardScreen
import com.chitieu.app.ui.DebtDetailScreen
import com.chitieu.app.ui.DebtEditScreen
import com.chitieu.app.ui.DebtListScreen
import com.chitieu.app.ui.EditScreen
import com.chitieu.app.ui.HistoryScreen
import com.chitieu.app.ui.ImageViewerScreen
import com.chitieu.app.ui.PeriodDetailScreen
import com.chitieu.app.ui.ReportKind
import com.chitieu.app.ui.ReportScreen
import com.chitieu.app.ui.SettingsScreen
import com.chitieu.app.ui.Tab
import com.chitieu.app.ui.VerifyPin
import com.chitieu.app.ui.Wimm

sealed interface Screen {
    // Gốc của từng tab
    data object Home : Screen
    data class Report(val kind: ReportKind = ReportKind.WEEK) : Screen
    data object Debts : Screen
    data object Settings : Screen

    // Màn hình mở chồng lên
    data class Edit(val type: TxType, val txId: Long? = null, val pendingId: Long? = null) : Screen
    data object History : Screen
    data class PeriodDetail(val periodId: Long) : Screen
    data class ImageViewer(val path: String) : Screen
    data class DebtEdit(val debtId: Long? = null) : Screen
    data class DebtDetail(val debtId: Long) : Screen
}

private fun Screen.tab(): Tab = when (this) {
    is Screen.Report -> Tab.STATS
    Screen.Debts, is Screen.DebtEdit, is Screen.DebtDetail -> Tab.DEBTS
    Screen.Settings -> Tab.SETTINGS
    else -> Tab.HOME
}

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN = "open"
    }

    /** Màn hình cần mở khi chạm vào thông báo. */
    private var openRequest by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openRequest = screenFor(intent)
        val repo = Repository.get(applicationContext)
        setContent {
            AppTheme {
                val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
                var refresh by remember { mutableIntStateOf(0) }
                val push: (Screen) -> Unit = { stack.add(it) }
                val pop: () -> Unit = {
                    if (stack.size > 1) stack.removeAt(stack.lastIndex)
                    refresh++
                }
                val goTab: (Screen) -> Unit = { root ->
                    stack.clear(); stack.add(root); refresh++
                }
                openRequest?.let { goTab(it); openRequest = null }

                // Trình xem ảnh là lớp phủ lên màn hình bên dưới, để màn nhập không mất dữ liệu.
                val viewer = stack.last() as? Screen.ImageViewer
                val baseIndex = stack.indexOfLast { it !is Screen.ImageViewer }
                val base = stack[baseIndex]
                // Các màn nhập liệu tự xử lý nút Back. Ở tab khác Trang chủ, Back quay về Trang chủ.
                BackHandler(enabled = base !is Screen.Edit && base !is Screen.DebtEdit && (stack.size > 1 || base != Screen.Home)) {
                    if (stack.size > 1) pop() else goTab(Screen.Home)
                }

                Box(Modifier.fillMaxSize().background(Wimm.colors.ivory)) {
                    key(baseIndex, base) {
                        when (val s = base) {
                            Screen.Home -> DashboardScreen(
                                repo = repo,
                                refreshKey = refresh,
                                onRefresh = { refresh++ },
                                onAdd = { push(Screen.Edit(it)) },
                                onEdit = { push(Screen.Edit(it.type, it.id)) },
                                onHistory = { push(Screen.History) },
                                onReport = { goTab(Screen.Report()) },
                                onPending = { push(Screen.Edit(it.type, pendingId = it.id)) },
                                onImage = { push(Screen.ImageViewer(it)) },
                            )
                            is Screen.Report -> ReportScreen(repo, s.kind)
                            Screen.Debts -> DebtListScreen(
                                repo, refresh,
                                onAdd = { push(Screen.DebtEdit()) },
                                onOpen = { push(Screen.DebtDetail(it.id)) },
                            )
                            Screen.Settings -> SettingsScreen()
                            is Screen.Edit -> EditScreen(
                                repo = repo,
                                initialType = s.type,
                                txId = s.txId,
                                pendingId = s.pendingId,
                                onDone = pop,
                                onImage = { push(Screen.ImageViewer(it)) },
                            )
                            Screen.History -> HistoryScreen(repo, onBack = pop, onOpen = { push(Screen.PeriodDetail(it)) })
                            is Screen.PeriodDetail -> PeriodDetailScreen(repo, s.periodId, onBack = pop, onImage = { push(Screen.ImageViewer(it)) })
                            is Screen.DebtEdit -> DebtEditScreen(repo, s.debtId, onDone = pop)
                            is Screen.DebtDetail -> DebtDetailScreen(
                                repo, s.debtId, refresh, onBack = pop, onEdit = { push(Screen.DebtEdit(s.debtId)) },
                            )
                            is Screen.ImageViewer -> Unit
                        }
                    }
                    if (stack.size == 1) {
                        BottomNav(
                            selected = base.tab(),
                            onSelect = { t ->
                                goTab(
                                    when (t) {
                                        Tab.HOME -> Screen.Home
                                        Tab.STATS -> Screen.Report()
                                        Tab.DEBTS -> Screen.Debts
                                        Tab.SETTINGS -> Screen.Settings
                                    }
                                )
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    if (viewer != null) {
                        BackHandler { pop() }
                        ImageViewerScreen(viewer.path, onBack = pop)
                    }
                    // Màn hình khoá PIN phủ lên trên cùng, giữ nguyên trạng thái bên dưới.
                    if (AppLock.locked) {
                        BackHandler { moveTaskToBack(true) }
                        VerifyPin(title = "WIMM", subtitle = "Nhập mã PIN để mở app", onSuccess = { AppLock.unlock() })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        screenFor(intent)?.let { openRequest = it }
    }

    private fun screenFor(intent: Intent?): Screen? = when (intent?.getStringExtra(EXTRA_OPEN)) {
        "week" -> Screen.Report(ReportKind.WEEK)
        "month" -> Screen.Report(ReportKind.MONTH)
        "debts" -> Screen.Debts
        else -> null
    }

    override fun onStart() {
        super.onStart()
        AppLock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        AppLock.onBackground()
    }
}
