package com.chitieu.app

import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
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
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.Repository
import com.chitieu.app.ui.BudgetScreen
import com.chitieu.app.ui.GoalsScreen
import com.chitieu.app.ui.MissionsScreen
import com.chitieu.app.ui.PraiseHost
import com.chitieu.app.ui.RewardHistoryScreen
import com.chitieu.app.ui.WimmiScreen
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
    data object Pet : Screen
    data object Missions : Screen
    data object Settings : Screen

    // Màn hình mở chồng lên
    data class Edit(val type: TxType, val txId: Long? = null, val pendingId: Long? = null, val prefill: com.chitieu.app.ui.VoicePrefill? = null, val walletId: Long = 0) : Screen
    data class Wallet(val id: Long) : Screen
    data object History : Screen
    data class PeriodDetail(val periodId: Long) : Screen
    data class ImageViewer(val path: String) : Screen
    data class DebtEdit(val debtId: Long? = null) : Screen
    data class DebtDetail(val debtId: Long) : Screen
    data object Debts : Screen
    data object Budget : Screen
    data object Goals : Screen
    data object RewardHistory : Screen
}

private fun Screen.tab(): Tab = when (this) {
    is Screen.Report -> Tab.STATS
    Screen.Pet, Screen.RewardHistory -> Tab.PET
    Screen.Missions -> Tab.MISSIONS
    Screen.Settings -> Tab.SETTINGS
    else -> Tab.HOME
}

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN = "open"
    }

    /** Màn hình cần mở khi chạm vào thông báo. */
    private var openRequest by mutableStateOf<Screen?>(null)

    // Ngôn ngữ chọn trong app áp cho cả thành phần hệ thống (DatePicker, hộp thoại…)
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(I18n.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openRequest = screenFor(intent)
        handleShare(intent)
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
                openRequest?.let {
                    if (it == Screen.Debts) { goTab(Screen.Home); push(it) } else goTab(it)
                    openRequest = null
                }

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
                                onBudget = { push(Screen.Budget) },
                                onGoals = { push(Screen.Goals) },
                                onDebts = { push(Screen.Debts) },
                                onPet = { goTab(Screen.Pet) },
                                onMissions = { goTab(Screen.Missions) },
                                onEnableLife = { AppSettings.updateLifeEnabled(true); goTab(Screen.Pet) },
                                onVoiceEdit = { push(Screen.Edit(it.type, prefill = it, walletId = it.walletId)) },
                                onWallet = { push(Screen.Wallet(it)) },
                            )
                            is Screen.Report -> ReportScreen(repo, s.kind)
                            Screen.Pet -> WimmiScreen(repo, refresh, onHistory = { push(Screen.RewardHistory) }, onDisabled = { goTab(Screen.Home) })
                            Screen.Missions -> MissionsScreen(repo, refresh, onDisabled = { goTab(Screen.Home) })
                            Screen.RewardHistory -> RewardHistoryScreen(repo, onBack = pop)
                            Screen.Budget -> BudgetScreen(repo, onBack = pop)
                            Screen.Goals -> GoalsScreen(repo, onBack = pop)
                            Screen.Debts -> DebtListScreen(
                                repo, refresh,
                                onAdd = { push(Screen.DebtEdit()) },
                                onOpen = { push(Screen.DebtDetail(it.id)) },
                                onBack = pop,
                            )
                            Screen.Settings -> SettingsScreen()
                            is Screen.Edit -> EditScreen(
                                repo = repo,
                                initialType = s.type,
                                txId = s.txId,
                                pendingId = s.pendingId,
                                prefill = s.prefill,
                                initialWallet = s.walletId,
                                onDone = pop,
                                onImage = { push(Screen.ImageViewer(it)) },
                            )
                            is Screen.Wallet -> com.chitieu.app.ui.WalletScreen(
                                repo, s.id, refresh, onBack = pop,
                                onAdd = { type, w -> push(Screen.Edit(type, walletId = w)) },
                                onEdit = { push(Screen.Edit(it.type, it.id)) },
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
                            tabs = if (AppSettings.lifeEnabled) Tab.entries else listOf(Tab.HOME, Tab.STATS, Tab.SETTINGS),
                            selected = base.tab(),
                            onSelect = { t ->
                                goTab(
                                    when (t) {
                                        Tab.HOME -> Screen.Home
                                        Tab.STATS -> Screen.Report()
                                        Tab.PET -> Screen.Pet
                                        Tab.MISSIONS -> Screen.Missions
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
                    PraiseHost(Modifier.align(Alignment.TopCenter))
                    // Màn hình khoá PIN phủ lên trên cùng, giữ nguyên trạng thái bên dưới.
                    if (AppLock.locked) {
                        BackHandler { moveTaskToBack(true) }
                        VerifyPin(title = "WIMM", subtitle = t("Nhập mã PIN để mở app"), onSuccess = { AppLock.unlock() })
                    }
                }
            }
        }
    }

    /** Văn bản được chia sẻ vào WIMM (ví dụ tin nhắn từ Sberbank 900). */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        intent.action = null // không xử lý lại khi xoay màn hình
        lifecycleScope.launch {
            val msg = com.chitieu.app.notify.TextImport.import(this@MainActivity, text)
            android.widget.Toast.makeText(this@MainActivity, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
        screenFor(intent)?.let { openRequest = it }
    }

    private fun screenFor(intent: Intent?): Screen? = when (intent?.getStringExtra(EXTRA_OPEN)) {
        "week" -> Screen.Report(ReportKind.WEEK)
        "month" -> Screen.Report(ReportKind.MONTH)
        "debts" -> Screen.Debts
        "missions" -> Screen.Missions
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
