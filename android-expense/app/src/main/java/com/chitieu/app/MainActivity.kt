package com.chitieu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.chitieu.app.data.Repository
import com.chitieu.app.data.TxType
import com.chitieu.app.ui.AppLock
import com.chitieu.app.ui.AppTheme
import com.chitieu.app.ui.SettingsScreen
import com.chitieu.app.ui.VerifyPin
import com.chitieu.app.ui.DashboardScreen
import com.chitieu.app.ui.EditScreen
import com.chitieu.app.ui.HistoryScreen
import com.chitieu.app.ui.ImageViewerScreen
import com.chitieu.app.ui.PeriodDetailScreen

sealed interface Screen {
    data object Dashboard : Screen
    data class Edit(val type: TxType, val txId: Long? = null, val pendingId: Long? = null) : Screen
    data object Settings : Screen
    data object History : Screen
    data class PeriodDetail(val periodId: Long) : Screen
    data class ImageViewer(val path: String) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository.get(applicationContext)
        setContent {
            AppTheme {
                val stack = remember { mutableStateListOf<Screen>(Screen.Dashboard) }
                var refresh by remember { mutableIntStateOf(0) }
                val push: (Screen) -> Unit = { stack.add(it) }
                val pop: () -> Unit = {
                    if (stack.size > 1) stack.removeAt(stack.lastIndex)
                    refresh++
                }
                // Trình xem ảnh là lớp phủ lên màn hình bên dưới, để màn nhập không mất dữ liệu.
                val viewer = stack.last() as? Screen.ImageViewer
                val baseIndex = stack.indexOfLast { it !is Screen.ImageViewer }
                val base = stack[baseIndex]
                // EditScreen tự xử lý nút Back (để dọn ảnh tạm).
                BackHandler(enabled = stack.size > 1 && base !is Screen.Edit) { pop() }

                Box(Modifier.fillMaxSize()) {
                key(baseIndex, base) {
                when (val s = base) {
                    Screen.Dashboard -> DashboardScreen(
                        repo = repo,
                        refreshKey = refresh,
                        onRefresh = { refresh++ },
                        onAdd = { push(Screen.Edit(it)) },
                        onEdit = { push(Screen.Edit(it.type, it.id)) },
                        onHistory = { push(Screen.History) },
                        onSettings = { push(Screen.Settings) },
                        onPending = { push(Screen.Edit(it.type, pendingId = it.id)) },
                        onImage = { push(Screen.ImageViewer(it)) },
                    )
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
                    Screen.Settings -> SettingsScreen(onBack = pop)
                    is Screen.ImageViewer -> Unit
                }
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

    override fun onStart() {
        super.onStart()
        AppLock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        AppLock.onBackground()
    }
}
