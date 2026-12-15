package com.chitieu.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import com.chitieu.app.data.Backup
import com.chitieu.app.data.Repository
import com.chitieu.app.data.resetGame
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.CURRENCIES
import com.chitieu.app.data.NotificationParser
import com.chitieu.app.data.TxType
import com.chitieu.app.notify.BankNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AppEntry(val pkg: String, val label: String, val suggested: Boolean)

private val BANK_HINTS = listOf(
    "vcb", "vietcombank", "techcombank", "tcb", "mbbank", "mbmobile", "vietinbank", "bidv", "tpb", "acb",
    "vpbank", "sacombank", "agribank", "momo", "zalopay", "zalo.pay", "shb", "hdbank", "ocb", "msb", "vib",
    "timo", "cake", "viettelmoney", "viettelpay", "vnpay", "shopeepay", "seabank", "namabank", "bank",
    "wallet", "paypal", "messaging", "mms", "sms",
    // Nga
    "sber", "tinkoff", "tbank", "vtb", "alfabank", "raiffeisen", "gazprombank", "gpb", "otkritie",
    "pochtabank", "sovcombank", "rosbank", "mtsbank", "ozon", "yoomoney", "qiwi",
)

private enum class PinFlow { NONE, SETUP, DISABLE, CHANGE_VERIFY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    var listenerOn by remember { mutableStateOf(BankNotificationListener.isEnabled(context)) }
    fun notifGranted() = Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.POST_NOTIFICATIONS,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    var notifAllowed by remember { mutableStateOf(notifGranted()) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifAllowed = it }
    LifecycleResumeEffect(Unit) {
        listenerOn = BankNotificationListener.isEnabled(context)
        notifAllowed = notifGranted()
        onPauseOrDispose { }
    }
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    var testText by remember { mutableStateOf("") }
    var pinFlow by remember { mutableStateOf(PinFlow.NONE) }
    val scope = rememberCoroutineScope()
    val repo = remember { Repository.get(context) }
    var busy by remember { mutableStateOf(false) }
    var lastBackup by remember { mutableLongStateOf(AppSettings.lastBackupAt) }
    var restoreCandidate by remember { mutableStateOf<Pair<Uri, Backup.Info>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmResetGame by remember { mutableStateOf(false) }

    fun runTask(block: suspend () -> String) {
        busy = true
        scope.launch {
            message = try { block() } catch (e: Exception) { "Lỗi: ${e.message}" }
            busy = false
        }
    }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runTask {
            val info = Backup.export(context, repo, uri)
            lastBackup = info.createdAt
            "Đã sao lưu ${info.transactions} giao dịch, ${info.periods} kỳ, ${info.images} ảnh."
        }
    }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask {
            restoreCandidate = uri to Backup.inspect(context, uri)
            ""
        }
    }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != context.packageName }
                .map { pkg ->
                    val lower = pkg.lowercase()
                    AppEntry(pkg, BankNotificationListener.appLabel(context, pkg), BANK_HINTS.any { it in lower })
                }
                .sortedWith(compareByDescending<AppEntry> { it.suggested }.thenBy { it.label.lowercase() })
        }
    }

    fun open(vararg intents: Intent) {
        for (i in intents) {
            try {
                context.startActivity(i)
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Wimm.colors.ivory,
            topBar = {
                TopAppBar(
                    title = { Text("Cài đặt", style = MaterialTheme.typography.headlineMedium) },
                    navigationIcon = {
                        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") }
                    },
                    colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Wimm.colors.ivory),
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 120.dp)) {
                // ---------- Bảo mật ----------
                item { SectionTitle("Bảo mật") }
                item {
                    SwitchRow(
                        title = "Khoá app bằng mã PIN",
                        subtitle = "Hỏi mã PIN khi mở app hoặc quay lại sau 30 giây",
                        checked = AppSettings.pinEnabled,
                        onChange = { on -> pinFlow = if (on) PinFlow.SETUP else PinFlow.DISABLE },
                    )
                }
                if (AppSettings.pinEnabled) {
                    item {
                        Text(
                            "Đổi mã PIN",
                            Modifier.fillMaxWidth().clickable { pinFlow = PinFlow.CHANGE_VERIFY }.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    item {
                        Hint("Lưu ý: nếu quên mã PIN, chỉ có thể xoá dữ liệu của app (mất toàn bộ thu chi) để mở lại.")
                    }
                }

                // ---------- WIMM LIFE ----------
                if (com.chitieu.app.BuildConfig.LIFE) {
                item { SectionTitle("WIMM LIFE") }
                item {
                    SwitchRow(
                        title = "Bật WIMM LIFE",
                        subtitle = "Nuôi Wimmi bằng thói quen tài chính tốt. Tắt đi thì mọi chức năng tài chính vẫn giữ nguyên.",
                        checked = AppSettings.lifeEnabled,
                        onChange = { AppSettings.updateLifeEnabled(it) },
                    )
                }
                if (AppSettings.lifeEnabled) {
                    item {
                        SwitchRow(
                            title = "Thông báo của Wimmi",
                            subtitle = "Tối đa 1 lần/ngày khi có phần thưởng chờ nhận. Không nhắc nhở gây áp lực.",
                            checked = AppSettings.gameNotifications,
                            onChange = { AppSettings.updateGameNotifications(it) },
                        )
                    }
                    item {
                        Text(
                            "Xoá dữ liệu game",
                            color = Wimm.colors.expense,
                            modifier = Modifier.fillMaxWidth().clickable { confirmResetGame = true }.padding(16.dp),
                        )
                    }
                }
                item {
                    Hint(
                        "WIMM LIFE dùng các sự kiện: bạn tự tạo giao dịch, xem Tổng kết hoặc Ngân sách ít nhất 5 giây, góp vào mục tiêu tiết kiệm. " +
                            "Game không lưu số tiền, không có bảng xếp hạng. XP và Gem không phải tiền thật, không mua được bằng tiền thật."
                    )
                }
                }

                // ---------- Thông báo ----------
                item { SectionTitle("Tổng kết & nhắc nợ") }
                item {
                    SwitchRow(
                        title = "Tự động gửi tổng kết",
                        subtitle = "20:00 Chủ nhật (tuần), ngày cuối tháng (tháng) và nhắc khoản nợ đến hạn",
                        checked = AppSettings.autoReport && notifAllowed,
                        onChange = { on ->
                            AppSettings.updateAutoReport(on)
                            if (on && !notifAllowed && Build.VERSION.SDK_INT >= 33) {
                                askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                }

                // ---------- Sao lưu ----------
                item { SectionTitle("Sao lưu & khôi phục") }
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            if (lastBackup > 0) "Lần sao lưu gần nhất: ${dateTime(lastBackup)}" else "Chưa sao lưu lần nào",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                                        .format(java.util.Date())
                                    createBackup.launch("WIMM-backup-$stamp.zip")
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Backup, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Sao lưu")
                            }
                            OutlinedButton(
                                onClick = {
                                    pickBackup.launch(
                                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                                    )
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Restore, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Khôi phục")
                            }
                        }
                    }
                }
                item {
                    Hint(
                        "Bản sao lưu là 1 file .zip chứa giao dịch, các kỳ, ảnh hóa đơn và cài đặt (không gồm mã PIN). " +
                            "Lưu vào Google Drive, Telegram, máy tính… để không mất dữ liệu khi đổi máy. " +
                            "File không được mã hoá, hãy cất giữ cẩn thận."
                    )
                }

                // ---------- Tiền tệ ----------
                item { SectionTitle("Đơn vị tiền tệ") }
                items(CURRENCIES, key = { it.code }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { AppSettings.updateCurrency(c) }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = AppSettings.currency.code == c.code, onClick = { AppSettings.updateCurrency(c) })
                        Text("${c.name} (${c.code})", Modifier.weight(1f))
                        Text(money(1_234_567_89, c), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                    }
                }
                item { Hint("Đổi đơn vị chỉ đổi cách hiển thị, không quy đổi theo tỷ giá.") }

                // ---------- Đọc thông báo ----------
                if (com.chitieu.app.BuildConfig.NOTIFICATION_READER) {
                item { SectionTitle("Tự nhận diện thu/chi từ thông báo") }
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (listenerOn) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    null,
                                    tint = if (listenerOn) IncomeColor else ExpenseColor,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (listenerOn) "Đã cấp quyền đọc thông báo" else "Chưa cấp quyền đọc thông báo",
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "WIMM chỉ đọc thông báo của các app bạn tick bên dưới (ngân hàng, ví, tin nhắn SMS). " +
                                    "App không có quyền Internet nên nội dung không rời khỏi máy.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    val detail = if (Build.VERSION.SDK_INT >= 30) {
                                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                                            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                                            BankNotificationListener.component(context).flattenToString(),
                                        )
                                    } else null
                                    open(*listOfNotNull(detail, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)).toTypedArray())
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (listenerOn) "Mở cài đặt quyền" else "Cấp quyền đọc thông báo") }
                            if (!listenerOn && Build.VERSION.SDK_INT >= 33) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Nếu Android báo \"Chế độ cài đặt bị hạn chế\": vào Thông tin ứng dụng → menu ⋮ " +
                                        "góc trên → \"Cho phép chế độ cài đặt bị hạn chế\", rồi bấm lại nút trên.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                OutlinedButton(
                                    onClick = {
                                        open(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                                .setData(Uri.parse("package:${context.packageName}"))
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Mở thông tin ứng dụng") }
                            }
                        }
                    }
                }
                item {
                    SwitchRow(
                        title = "Tự động thêm, không cần xác nhận",
                        subtitle = "Tắt: giao dịch nhận diện được sẽ chờ bạn xác nhận trên màn hình chính",
                        checked = AppSettings.autoAdd,
                        onChange = { AppSettings.updateAutoAdd(it) },
                    )
                }
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Thử nhận diện", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Dán nội dung một thông báo ngân hàng để xem WIMM hiểu thế nào.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = testText,
                            onValueChange = { testText = it },
                            placeholder = { Text("VD: TK 0123 +500,000VND lúc 10:20. SD: 2,000,000VND. ND: luong") },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            minLines = 2,
                        )
                        if (testText.isNotBlank()) {
                            val r = NotificationParser.parse("", testText)
                            Text(
                                if (r == null) "Không nhận diện được giao dịch"
                                else (if (r.type == TxType.INCOME) "Thu " else "Chi ") + money(r.amount) + " · " + r.note,
                                color = when (r?.type) {
                                    TxType.INCOME -> IncomeColor
                                    TxType.EXPENSE -> ExpenseColor
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            "Ứng dụng được theo dõi (${AppSettings.monitoredApps.size})",
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            placeholder = { Text("Tìm ứng dụng") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                }
                val list = apps
                if (list == null) {
                    item { Hint("Đang tải danh sách ứng dụng…") }
                } else {
                    val shown = list.filter {
                        query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)
                    }
                    items(shown, key = { it.pkg }) { a ->
                        val checked = a.pkg in AppSettings.monitoredApps
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { AppSettings.setMonitored(a.pkg, !checked) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked, { AppSettings.setMonitored(a.pkg, it) })
                            Column(Modifier.weight(1f)) {
                                Text(a.label)
                                Text(
                                    a.pkg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (a.suggested) {
                                Text(
                                    "Gợi ý",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 12.dp),
                                )
                            }
                        }
                    }
                }
                } else {
                    item { SectionTitle("Tự nhận diện thu/chi từ thông báo") }
                    item {
                        Hint(
                            "Bản Lite không tự đọc thông báo (để Google Play Protect không chặn khi cài). " +
                                "Thay vào đó, bạn có thể đưa tin nhắn ngân hàng vào WIMM theo 2 cách:\n" +
                                "• Trong app Tin nhắn, nhấn giữ tin nhắn của 900 / ngân hàng → Chia sẻ → WIMM.\n" +
                                "• Sao chép nội dung tin nhắn hoặc thông báo, rồi bấm nút dưới đây.\n" +
                                "Giao dịch nhận diện được sẽ hiện ở Trang chủ để bạn xác nhận."
                        )
                    }
                    item {
                        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                        Button(
                            onClick = {
                                val text = clipboard.getText()?.text.orEmpty()
                                scope.launch { message = com.chitieu.app.notify.TextImport.import(context, text, "Dán") }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) { Text("Dán tin nhắn ngân hàng đã sao chép") }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }

        if (busy) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).clickable(enabled = false) {},
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
        }

        restoreCandidate?.let { (uri, info) ->
            AlertDialog(
                onDismissRequest = { restoreCandidate = null },
                title = { Text("Khôi phục dữ liệu?") },
                text = {
                    Text(
                        "Bản sao lưu lúc ${dateTime(info.createdAt)}: ${info.transactions} giao dịch, " +
                            "${info.periods} kỳ, ${info.images} ảnh.\n\n" +
                            "Toàn bộ dữ liệu hiện tại trên máy sẽ bị THAY THẾ. Nên sao lưu dữ liệu hiện tại trước nếu cần."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        restoreCandidate = null
                        runTask {
                            val r = Backup.restore(context, repo, uri)
                            "Đã khôi phục ${r.transactions} giao dịch, ${r.periods} kỳ, ${r.images} ảnh."
                        }
                    }) { Text("Khôi phục", color = ExpenseColor) }
                },
                dismissButton = { TextButton(onClick = { restoreCandidate = null }) { Text("Hủy") } },
            )
        }

        message?.takeIf { it.isNotEmpty() }?.let { m ->
            AlertDialog(
                onDismissRequest = { message = null },
                text = { Text(m) },
                confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
            )
        }

        if (confirmResetGame) {
            AlertDialog(
                onDismissRequest = { confirmResetGame = false },
                title = { Text("Xoá dữ liệu game?") },
                text = { Text("Wimmi, cấp độ, XP, Gem, nhiệm vụ và phòng sẽ bị xoá. Giao dịch, ngân sách, mục tiêu và sổ nợ giữ nguyên.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmResetGame = false
                        scope.launch { repo.resetGame(); com.chitieu.app.data.DataEvents.bump(); message = "Đã xoá dữ liệu game." }
                    }) { Text("Xoá", color = Wimm.colors.expense) }
                },
                dismissButton = { TextButton(onClick = { confirmResetGame = false }) { Text("Hủy") } },
            )
        }

        // ---------- Luồng nhập PIN (phủ toàn màn hình) ----------
        if (pinFlow != PinFlow.NONE) {
            BackHandler { pinFlow = PinFlow.NONE }
            when (pinFlow) {
                PinFlow.SETUP -> SetupPin(
                    onDone = { AppSettings.setPin(it); AppLock.unlock(); pinFlow = PinFlow.NONE },
                    onCancel = { pinFlow = PinFlow.NONE },
                )
                PinFlow.DISABLE -> VerifyPin(
                    title = "Tắt khoá PIN",
                    subtitle = "Nhập mã PIN hiện tại",
                    onSuccess = { AppSettings.setPin(null); pinFlow = PinFlow.NONE },
                    onCancel = { pinFlow = PinFlow.NONE },
                )
                PinFlow.CHANGE_VERIFY -> VerifyPin(
                    title = "Đổi mã PIN",
                    subtitle = "Nhập mã PIN hiện tại",
                    onSuccess = { pinFlow = PinFlow.SETUP },
                    onCancel = { pinFlow = PinFlow.NONE },
                )
                PinFlow.NONE -> Unit
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
        color = Wimm.colors.goldDeep,
        modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange)
    }
}
