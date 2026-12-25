package com.chitieu.app.ui

import com.chitieu.app.t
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.chitieu.app.I18n
import androidx.compose.foundation.layout.heightIn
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
    // Quốc tế
    "chase", "wellsfargo", "bankofamerica", "bofa", "citi", "capitalone", "usbank", "pnc", "discover", "amex",
    "americanexpress", "venmo", "zelle", "cashapp", "squareup", "barclays", "hsbc", "lloyds", "natwest", "monzo",
    "starling", "revolut", "wise", "transferwise", "n26", "santander", "bbva", "caixa", "ing", "commerzbank",
    "sparkasse", "dkb", "postbank", "bnpparibas", "societegenerale", "creditagricole", "unicredit", "intesa",
    "pkobp", "mbank", "ziraat", "garanti", "akbank", "isbank", "yapikredi", "privat24", "monobank", "kaspi",
    "halyk", "nubank", "itau", "bradesco", "inter", "mercadopago", "bancolombia", "paytm", "phonepe", "gpay",
    "google.android.apps.nbu", "sbi", "hdfc", "icici", "axis", "kotak", "dbs", "posb", "ocbc", "uob", "maybank",
    "cimb", "bca", "mandiri", "bri", "bni", "gojek", "ovo", "dana", "gcash", "paymaya", "kbank", "scb",
    "krungthai", "bangkokbank", "truemoney", "alipay", "eg.android.alipay", "tencent.mm", "kakaobank", "toss",
    "shinhan", "kbstar", "wooribank", "rakuten", "paypay", "mufg", "smbc", "mizuho", "commbank", "anz", "westpac",
    "nab", "rbc", "td", "scotiabank", "bmo", "cibc", "emirates", "adcb", "fab", "absa", "fnb", "standardbank", "mpesa",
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
    var showCurrencies by remember { mutableStateOf(false) }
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
            message = try { block() } catch (e: Exception) { t("Lỗi: {0}", e.message) }
            busy = false
        }
    }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runTask {
            val info = Backup.export(context, repo, uri)
            lastBackup = info.createdAt
            t("Đã sao lưu {0} giao dịch, {1} kỳ, {2} ảnh.", info.transactions, info.periods, info.images)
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
                    title = { Text(t("Cài đặt"), style = MaterialTheme.typography.headlineMedium) },
                    navigationIcon = {
                        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) }
                    },
                    colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Wimm.colors.ivory),
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 120.dp)) {
                // ---------- Ví ----------
                item { SectionTitle(t("Ví")) }
                item { WalletManager() }
                item { Hint(t("Bấm vào ví để đổi tên, biểu tượng, màu, số dư ban đầu hoặc đặt làm ví mặc định.")) }

                // ---------- Bảo mật ----------
                item { SectionTitle(t("Bảo mật")) }
                item {
                    SwitchRow(
                        title = t("Khoá app bằng mã PIN"),
                        subtitle = t("Hỏi mã PIN khi mở app hoặc quay lại sau 30 giây"),
                        checked = AppSettings.pinEnabled,
                        onChange = { on -> pinFlow = if (on) PinFlow.SETUP else PinFlow.DISABLE },
                    )
                }
                if (AppSettings.pinEnabled) {
                    item {
                        Text(
                            t("Đổi mã PIN"),
                            Modifier.fillMaxWidth().clickable { pinFlow = PinFlow.CHANGE_VERIFY }.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    item {
                        Hint(t("Lưu ý: nếu quên mã PIN, chỉ có thể xoá dữ liệu của app (mất toàn bộ thu chi) để mở lại."))
                    }
                }

                // ---------- WIMM LIFE ----------
                if (com.chitieu.app.BuildConfig.LIFE) {
                item { SectionTitle("WIMM LIFE") }
                item {
                    SwitchRow(
                        title = t("Bật WIMM LIFE"),
                        subtitle = t("Nuôi Wimmi bằng thói quen tài chính tốt. Tắt đi thì mọi chức năng tài chính vẫn giữ nguyên."),
                        checked = AppSettings.lifeEnabled,
                        onChange = { AppSettings.updateLifeEnabled(it) },
                    )
                }
                if (AppSettings.lifeEnabled) {
                    item {
                        SwitchRow(
                            title = t("Thông báo của Wimmi"),
                            subtitle = t("Tối đa 1 lần/ngày khi có phần thưởng chờ nhận. Không nhắc nhở gây áp lực."),
                            checked = AppSettings.gameNotifications,
                            onChange = { AppSettings.updateGameNotifications(it) },
                        )
                    }
                    item {
                        Text(
                            t("Xoá dữ liệu game"),
                            color = Wimm.colors.expense,
                            modifier = Modifier.fillMaxWidth().clickable { confirmResetGame = true }.padding(16.dp),
                        )
                    }
                }
                item {
                    Hint(
                        t("WIMM LIFE dùng các sự kiện: bạn tự tạo giao dịch, xem Tổng kết hoặc Ngân sách ít nhất 5 giây, góp vào mục tiêu tiết kiệm. ") +
                            t("Game không lưu số tiền, không có bảng xếp hạng. XP và Gem không phải tiền thật, không mua được bằng tiền thật.")
                    )
                }
                }

                // ---------- Thông báo ----------
                item { SectionTitle(t("Tổng kết & nhắc nợ")) }
                item {
                    SwitchRow(
                        title = t("Tự động gửi tổng kết"),
                        subtitle = t("20:00 Chủ nhật (tuần), ngày cuối tháng (tháng) và nhắc khoản nợ đến hạn"),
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
                item { SectionTitle(t("Sao lưu & khôi phục")) }
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            if (lastBackup > 0) t("Lần sao lưu gần nhất: {0}", dateTime(lastBackup)) else t("Chưa sao lưu lần nào"),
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
                                Text(t("Sao lưu"))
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
                                Text(t("Khôi phục"))
                            }
                        }
                    }
                }
                item {
                    Hint(
                        t("Bản sao lưu là 1 file .zip chứa giao dịch, các kỳ, ảnh hóa đơn và cài đặt (không gồm mã PIN). ") +
                            t("Lưu vào Google Drive, Telegram, máy tính… để không mất dữ liệu khi đổi máy. ") +
                            t("File không được mã hoá, hãy cất giữ cẩn thận.")
                    )
                }

                // ---------- Ngôn ngữ ----------
                item { SectionTitle(t("Ngôn ngữ")) }
                val langOptions = listOf("system" to t("Theo điện thoại ({0})", I18n.LANGUAGES[I18n.systemLanguage()] ?: "")) +
                    I18n.LANGUAGES.entries.map { it.key to it.value }
                items(langOptions, key = { "lang_" + it.first }) { (code, label) ->
                    val pick = {
                        if (AppSettings.language != code) {
                            AppSettings.updateLanguage(context, code)
                            (context as? android.app.Activity)?.recreate()
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = pick).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = AppSettings.language == code, onClick = pick)
                        Text(label, Modifier.weight(1f))
                    }
                }

                // ---------- Tiền tệ ----------
                item { SectionTitle(t("Đơn vị tiền tệ")) }
                item {
                    val cur = AppSettings.currency
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable { showCurrencies = true }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${cur.name} (${cur.code})", style = MaterialTheme.typography.titleSmall)
                                Text(money(1_234_567_89, cur), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(t("Đổi"), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                item { Hint(t("Đổi đơn vị chỉ đổi cách hiển thị, không quy đổi theo tỷ giá.")) }

                // ---------- Đọc thông báo ----------
                if (com.chitieu.app.BuildConfig.NOTIFICATION_READER) {
                item { SectionTitle(t("Tự nhận diện thu/chi từ thông báo")) }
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
                                    if (listenerOn) t("Đã cấp quyền đọc thông báo") else t("Chưa cấp quyền đọc thông báo"),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                t("WIMM chỉ đọc thông báo của các app bạn tick bên dưới (ngân hàng, ví, tin nhắn SMS). ") +
                                    t("App không có quyền Internet nên nội dung không rời khỏi máy."),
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
                            ) { Text(if (listenerOn) t("Mở cài đặt quyền") else t("Cấp quyền đọc thông báo")) }
                            if (!listenerOn && Build.VERSION.SDK_INT >= 33) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    t("Nếu Android báo \"Chế độ cài đặt bị hạn chế\": vào Thông tin ứng dụng → menu ⋮ ") +
                                        t("góc trên → \"Cho phép chế độ cài đặt bị hạn chế\", rồi bấm lại nút trên."),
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
                                ) { Text(t("Mở thông tin ứng dụng")) }
                            }
                        }
                    }
                }
                item {
                    SwitchRow(
                        title = t("Tự động thêm, không cần xác nhận"),
                        subtitle = t("Tắt: giao dịch nhận diện được sẽ chờ bạn xác nhận trên màn hình chính"),
                        checked = AppSettings.autoAdd,
                        onChange = { AppSettings.updateAutoAdd(it) },
                    )
                }
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(t("Thử nhận diện"), fontWeight = FontWeight.SemiBold)
                        Text(
                            t("Dán nội dung một thông báo ngân hàng để xem WIMM hiểu thế nào."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = testText,
                            onValueChange = { testText = it },
                            placeholder = { Text(t("VD: TK 0123 +500,000VND lúc 10:20. SD: 2,000,000VND. ND: luong")) },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            minLines = 2,
                        )
                        if (testText.isNotBlank()) {
                            val r = NotificationParser.parse("", testText)
                            Text(
                                if (r == null) t("Không nhận diện được giao dịch")
                                else (if (r.type == TxType.INCOME) t("Thu {0}", money(r.amount)) else t("Chi {0}", money(r.amount))) + " · " + r.note,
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
                            t("Ứng dụng được theo dõi ({0})", AppSettings.monitoredApps.size),
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            placeholder = { Text(t("Tìm ứng dụng")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                }
                val list = apps
                if (list == null) {
                    item { Hint(t("Đang tải danh sách ứng dụng…")) }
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
                                    t("Gợi ý"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 12.dp),
                                )
                            }
                        }
                    }
                }
                } else {
                    item { SectionTitle(t("Tự nhận diện thu/chi từ thông báo")) }
                    item {
                        Hint(
                            t("Bản Lite không tự đọc thông báo (để Google Play Protect không chặn khi cài). ") +
                                t("Thay vào đó, bạn có thể đưa tin nhắn ngân hàng vào WIMM theo 2 cách:\n") +
                                t("• Trong app Tin nhắn, nhấn giữ tin nhắn của 900 / ngân hàng → Chia sẻ → WIMM.\n") +
                                t("• Sao chép nội dung tin nhắn hoặc thông báo, rồi bấm nút dưới đây.\n") +
                                t("Giao dịch nhận diện được sẽ hiện ở Trang chủ để bạn xác nhận.")
                        )
                    }
                    item {
                        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                        Button(
                            onClick = {
                                val text = clipboard.getText()?.text.orEmpty()
                                scope.launch { message = com.chitieu.app.notify.TextImport.import(context, text, t("Dán")) }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) { Text(t("Dán tin nhắn ngân hàng đã sao chép")) }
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
                title = { Text(t("Khôi phục dữ liệu?")) },
                text = {
                    Text(
                        t("Bản sao lưu lúc {0}: {1} giao dịch, ", dateTime(info.createdAt), info.transactions) +
                            t("{0} kỳ, {1} ảnh.\n\n", info.periods, info.images) +
                            t("Toàn bộ dữ liệu hiện tại trên máy sẽ bị THAY THẾ. Nên sao lưu dữ liệu hiện tại trước nếu cần.")
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        restoreCandidate = null
                        runTask {
                            val r = Backup.restore(context, repo, uri)
                            t("Đã khôi phục {0} giao dịch, {1} kỳ, {2} ảnh.", r.transactions, r.periods, r.images)
                        }
                    }) { Text(t("Khôi phục"), color = ExpenseColor) }
                },
                dismissButton = { TextButton(onClick = { restoreCandidate = null }) { Text(t("Hủy")) } },
            )
        }

        if (showCurrencies) {
            var cq by remember { mutableStateOf("") }
            val list = CURRENCIES.filter { cq.isBlank() || it.code.contains(cq, true) || it.name.contains(cq, true) || it.symbol.contains(cq, true) }
            AlertDialog(
                onDismissRequest = { showCurrencies = false },
                title = { Text(t("Đơn vị tiền tệ")) },
                text = {
                    Column {
                        OutlinedTextField(cq, { cq = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(t("Tìm: USD, euro, рубль…")) })
                        Spacer(Modifier.height(8.dp))
                        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                            list.forEach { c ->
                                val pick = { AppSettings.updateCurrency(c); showCurrencies = false }
                                Row(Modifier.fillMaxWidth().clickable(onClick = pick), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = AppSettings.currency.code == c.code, onClick = pick)
                                    Column(Modifier.weight(1f)) {
                                        Text("${c.name} (${c.code})", style = MaterialTheme.typography.bodyMedium)
                                        Text(money(1_234_567_89, c), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showCurrencies = false }) { Text(t("Đóng")) } },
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
                title = { Text(t("Xoá dữ liệu game?")) },
                text = { Text(t("Wimmi, cấp độ, XP, Gem, nhiệm vụ và phòng sẽ bị xoá. Giao dịch, ngân sách, mục tiêu và sổ nợ giữ nguyên.")) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmResetGame = false
                        scope.launch { repo.resetGame(); com.chitieu.app.data.DataEvents.bump(); message = t("Đã xoá dữ liệu game.") }
                    }) { Text(t("Xoá"), color = Wimm.colors.expense) }
                },
                dismissButton = { TextButton(onClick = { confirmResetGame = false }) { Text(t("Hủy")) } },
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
                    title = t("Tắt khoá PIN"),
                    subtitle = t("Nhập mã PIN hiện tại"),
                    onSuccess = { AppSettings.setPin(null); pinFlow = PinFlow.NONE },
                    onCancel = { pinFlow = PinFlow.NONE },
                )
                PinFlow.CHANGE_VERIFY -> VerifyPin(
                    title = t("Đổi mã PIN"),
                    subtitle = t("Nhập mã PIN hiện tại"),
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
