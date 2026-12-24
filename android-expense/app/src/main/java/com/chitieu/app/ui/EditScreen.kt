package com.chitieu.app.ui

import com.chitieu.app.t
import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import com.chitieu.app.data.AppSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.chitieu.app.data.Images
import com.chitieu.app.data.rememberAppWallet
import com.chitieu.app.data.walletForApp
import com.chitieu.app.data.walletStats
import androidx.compose.material.icons.filled.Mic
import com.chitieu.app.data.DebtLink
import com.chitieu.app.data.DebtDirection
import com.chitieu.app.data.DebtDetector
import com.chitieu.app.data.DebtAction
import com.chitieu.app.data.Debt
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material3.RadioButton
import androidx.compose.material3.FilterChip
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Transaction
import com.chitieu.app.data.TxType
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    repo: Repository,
    initialType: TxType,
    txId: Long?,
    pendingId: Long?,
    onDone: () -> Unit,
    onImage: (String) -> Unit,
    prefill: VoicePrefill? = null,
    initialWallet: Long = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(initialType) }
    val income = type == TxType.INCOME
    val accent = if (income) IncomeColor else ExpenseColor
    val currency = AppSettings.currency

    var original by remember { mutableStateOf<Transaction?>(null) }
    var loaded by remember { mutableStateOf(txId == null && pendingId == null) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var imagePath by remember { mutableStateOf<String?>(null) }
    // Ảnh mới tạo trong lần sửa này: xoá nếu không dùng tới.
    val newImages = remember { mutableStateListOf<String>() }
    var importing by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var amountError by remember { mutableStateOf(false) }
    // ---- Ví: chỉ hiện khi có từ 2 ví trở lên
    var walletStats by remember { mutableStateOf<List<com.chitieu.app.data.WalletStat>>(emptyList()) }
    var walletId by remember { mutableStateOf(initialWallet) }
    var pendingPkg by remember { mutableStateOf<String?>(null) }

    // ---- Sổ nợ: cho mượn = chi, đi vay = thu, trả nợ ghi vào khoản đang mở ----
    var openDebts by remember { mutableStateOf<List<Debt>>(emptyList()) }
    var link by remember { mutableStateOf<DebtLink?>(null) }
    var debtMode by remember { mutableStateOf(DebtMode.NONE) }
    var debtTouched by remember { mutableStateOf(false) }
    var person by remember { mutableStateOf("") }
    var personTouched by remember { mutableStateOf(false) }
    var personError by remember { mutableStateOf(false) }
    var dueAt by remember { mutableStateOf<Long?>(null) }
    var showDue by remember { mutableStateOf(false) }
    var repayId by remember { mutableStateOf<Long?>(null) }
    val repayCandidates = openDebts.filter { it.direction == DebtDetector.directionFor(type, repay = true) }

    // Nói vào ô nội dung: điền Thu/Chi, số tiền, nội dung, ngày từ câu nói
    fun applyVoice(text: String) {
        val r = com.chitieu.app.data.VoiceParser.parse(text)
        r.type?.let { if (link == null) type = it }
        r.amount?.let { amount = minorToAmount(it, currency); amountError = false }
        val cur = r.currency?.takeIf { it != currency.code }
        note = listOfNotNull(r.note.ifBlank { null }, cur?.let { "($it)" }).joinToString(" ").ifBlank { note }
        if (r.daysAgo > 0) createdAt = System.currentTimeMillis() - r.daysAgo * 86_400_000L
    }
    val listen = rememberVoiceInput(::applyVoice)

    LaunchedEffect(txId, pendingId) {
        openDebts = repo.openDebts()
        walletStats = repo.walletStats()
        if (walletId == 0L) walletId = walletStats.firstOrNull { it.wallet.isDefault }?.wallet?.id ?: walletStats.firstOrNull()?.wallet?.id ?: 0
        if (prefill != null && txId == null && pendingId == null) {
            type = prefill.type
            prefill.amount?.let { amount = minorToAmount(it, currency) }
            note = prefill.note
            createdAt = prefill.createdAt
        }
        if (txId != null) link = repo.debtLink(txId)
        if (txId != null) {
            repo.transaction(txId)?.let {
                original = it
                type = it.type
                amount = minorToAmount(it.amount, currency)
                note = it.note
                createdAt = it.createdAt
                imagePath = it.imagePath
                if (it.walletId > 0) walletId = it.walletId
            }
        } else if (pendingId != null) {
            repo.pending(pendingId)?.let {
                type = it.type
                amount = minorToAmount(it.amount, currency)
                note = it.note
                createdAt = it.postedAt
                pendingPkg = it.packageName
                repo.walletForApp(it.packageName)?.let { w -> walletId = w }
            }
        }
        loaded = true
    }

    // Tự đoán từ nội dung (VD "Cho Minh mượn", "Vay chị Lan", "Олег вернул долг") cho tới khi người dùng tự chọn
    LaunchedEffect(note, type, openDebts, loaded) {
        if (!loaded || link != null || txId != null || debtTouched) return@LaunchedEffect
        when (val a = DebtDetector.detect(type, amountToMinor(amount) ?: 0, note, openDebts, strict = false)) {
            DebtAction.None -> debtMode = DebtMode.NONE
            is DebtAction.NewDebt -> {
                debtMode = DebtMode.NEW
                if (!personTouched && a.person.isNotBlank()) person = a.person
            }
            is DebtAction.Repay -> { debtMode = DebtMode.REPAY; repayId = a.debtId }
        }
    }
    LaunchedEffect(type, repayCandidates.size) {
        if (debtMode == DebtMode.REPAY && repayCandidates.none { it.id == repayId }) {
            repayId = repayCandidates.singleOrNull()?.id
            if (repayCandidates.isEmpty()) debtMode = DebtMode.NONE
        }
    }

    fun cancel() {
        newImages.forEach { File(it).delete() }
        onDone()
    }
    BackHandler { cancel() }

    fun importUri(uri: Uri) {
        importing = true
        scope.launch {
            try {
                val path = Images.importBill(context, uri, repo.billDir)
                newImages += path
                imagePath = path
            } catch (e: Exception) {
                Toast.makeText(context, t("Không đọc được ảnh: {0}", e.message), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::importUri)
    }
    val cameraUri = remember {
        val f = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "capture.jpg") }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) importUri(cameraUri)
    }

    fun save() {
        val value = amountToMinor(amount)
        if (value == null || value <= 0) {
            amountError = true
            return
        }
        val action = when {
            link != null || original != null -> DebtAction.None
            debtMode == DebtMode.NEW -> {
                if (person.isBlank()) { personError = true; return }
                DebtAction.NewDebt(person.trim(), dueAt)
            }
            debtMode == DebtMode.REPAY && repayId != null -> DebtAction.Repay(repayId!!)
            else -> DebtAction.None
        }
        scope.launch {
            val periodId = original?.periodId ?: repo.currentPeriod().id
            repo.saveWithDebt(
                Transaction(
                    id = original?.id ?: 0,
                    periodId = periodId,
                    type = type,
                    amount = value,
                    note = note.trim(),
                    createdAt = createdAt,
                    imagePath = if (income) null else imagePath,
                    walletId = walletId,
                ),
                action,
            )
            pendingId?.let { repo.resolvePending(it) }
            // nhớ: thông báo của app này lần sau vào đúng ví đã chọn
            pendingPkg?.let { if (walletStats.size >= 2) repo.rememberAppWallet(it, walletId) }
            if (original == null) Praise.show(t("Tuyệt vời! Bạn đang làm chủ tiền của mình."), Mood.HAPPY)
            // Dọn ảnh không còn dùng
            val keep = if (income) null else imagePath
            original?.imagePath?.takeIf { it != keep }?.let { File(it).delete() }
            newImages.filter { it != keep }.forEach { File(it).delete() }
            onDone()
        }
    }

    Scaffold(
        containerColor = Wimm.colors.ivory,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Wimm.colors.ivory),
                title = {
                    Text(
                        when {
                            txId != null -> t("Sửa giao dịch")
                            pendingId != null -> t("Xác nhận giao dịch")
                            income -> t("Thêm khoản thu")
                            else -> t("Thêm khoản chi")
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::cancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Quay lại"))
                    }
                },
                actions = {
                    if (txId != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = t("Xoá"))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (!loaded) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Khoản đã gắn Sổ nợ không đổi Thu ↔ Chi được (xoá rồi tạo lại nếu cần)
            PillToggle(listOf(t("Thu"), t("Chi")), if (income) 0 else 1, { if (link == null) type = if (it == 0) TxType.INCOME else TxType.EXPENSE })
            PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp) {
            OutlinedTextField(
                value = amount,
                onValueChange = { v ->
                    amount = cleanAmountInput(v, currency)
                    amountError = false
                },
                label = { Text(t("Số tiền ({0})", currency.symbol)) },
                isError = amountError,
                supportingText = if (amountError) ({ Text(t("Nhập số tiền lớn hơn 0")) }) else null,
                singleLine = true,
                textStyle = MoneyStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = accent),
                shape = RoundedCornerShape(16.dp),
                visualTransformation = AmountTransformation(currency),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(if (income) t("Lý do nhận tiền") else t("Nội dung chi tiêu")) },
                trailingIcon = {
                    IconButton(onClick = listen) { Icon(Icons.Default.Mic, contentDescription = t("Nói để ghi thu chi"), tint = Wimm.colors.emerald) }
                },
                placeholder = { Text(if (income) t("VD: Lương tháng 12, thưởng...") else t("VD: Ăn trưa, đổ xăng...")) },
                minLines = 2,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            }
            if (walletStats.size >= 2) {
                Text(if (income) t("Thu vào ví") else t("Chi từ ví"), style = MaterialTheme.typography.titleSmall, color = Wimm.colors.ink)
                WalletPicker(walletStats.map { it.wallet }, walletId, { walletId = it })
                val st = walletStats.firstOrNull { it.wallet.id == walletId }
                val v = amountToMinor(amount) ?: 0
                if (st != null) {
                    // minh bạch: số dư ví sau khoản này (khoản đang sửa đã nằm trong số dư)
                    val already = original?.takeIf { it.walletId == walletId }?.let { if (it.type == TxType.INCOME) it.amount else -it.amount } ?: 0
                    val after = st.balance - already + if (income) v else -v
                    Text(
                        t("Số dư {0} sau khoản này: {1}", st.wallet.name, money(after)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (after < 0) Wimm.colors.expense else Wimm.colors.inkMuted,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1.3f)) {
                    Icon(Icons.Default.CalendarMonth, null)
                    Spacer(Modifier.width(6.dp))
                    Text(date(createdAt), maxLines = 1)
                }
                OutlinedButton(onClick = { showTime = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Schedule, null)
                    Spacer(Modifier.width(6.dp))
                    Text(time(createdAt), maxLines = 1)
                }
            }

            DebtSection(
                income = income,
                link = link,
                mode = debtMode,
                onMode = { debtMode = it; debtTouched = true },
                person = person,
                onPerson = { person = it; personTouched = true; personError = false },
                personError = personError,
                dueAt = dueAt,
                onPickDue = { showDue = true },
                onClearDue = { dueAt = null },
                candidates = repayCandidates,
                repayId = repayId,
                onRepay = { repayId = it; debtTouched = true },
            )

            if (!income) {
                Text(t("Ảnh hóa đơn"), style = MaterialTheme.typography.titleMedium, color = Wimm.colors.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !importing,
                    ) {
                        Icon(Icons.Default.PhotoLibrary, null)
                        Spacer(Modifier.width(6.dp))
                        Text(t("Thư viện"))
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                takePicture.launch(cameraUri)
                            } catch (e: ActivityNotFoundException) {
                                Toast.makeText(context, t("Không tìm thấy ứng dụng camera"), Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !importing,
                    ) {
                        Icon(Icons.Default.PhotoCamera, null)
                        Spacer(Modifier.width(6.dp))
                        Text(t("Chụp bill"))
                    }
                }
                if (importing) {
                    Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                imagePath?.let { path ->
                    Box {
                        LocalImage(
                            path,
                            Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onImage(path) },
                            reqSize = 1000,
                            contentScale = ContentScale.Crop,
                        )
                        FilledIconButton(
                            onClick = { imagePath = null },
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(36.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = t("Bỏ ảnh"))
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = ::save,
                enabled = !importing,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (income) Wimm.colors.emeraldDeep else Wimm.colors.expense),
            ) {
                Text(t("Lưu"))
            }
        }
    }

    if (showDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = toUtcMidnight(createdAt))
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { createdAt = withDate(createdAt, it) }
                    showDate = false
                }) { Text(t("Chọn")) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(t("Hủy")) } },
        ) {
            DatePicker(state)
        }
    }

    if (showDue) {
        val state = rememberDatePickerState(initialSelectedDateMillis = toUtcMidnight(dueAt ?: (System.currentTimeMillis() + 30 * 86_400_000L)))
        DatePickerDialog(
            onDismissRequest = { showDue = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { dueAt = withDate(createdAt, it) }
                    showDue = false
                }) { Text(t("Chọn")) }
            },
            dismissButton = { TextButton(onClick = { showDue = false }) { Text(t("Hủy")) } },
        ) {
            DatePicker(state)
        }
    }

    if (showTime) {
        val cal = Calendar.getInstance().apply { timeInMillis = createdAt }
        val state = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = Fmt.is24h(),
        )
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = {
                    createdAt = Calendar.getInstance().apply {
                        timeInMillis = createdAt
                        set(Calendar.HOUR_OF_DAY, state.hour)
                        set(Calendar.MINUTE, state.minute)
                        set(Calendar.SECOND, 0)
                    }.timeInMillis
                    showTime = false
                }) { Text(t("Chọn")) }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text(t("Hủy")) } },
            text = { TimePicker(state) },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("Xoá giao dịch?")) },
            text = {
                Text(
                    t("Giao dịch và ảnh đính kèm sẽ bị xoá vĩnh viễn.") + when {
                        link == null -> ""
                        link!!.paymentId == null -> "\n\n" + t("Khoản nợ \"{0}\" trong Sổ nợ cũng sẽ bị xoá.", link!!.debt.person)
                        else -> "\n\n" + t("Lần trả nợ này trong Sổ nợ cũng sẽ bị xoá.")
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        original?.let { repo.delete(it) }
                        newImages.forEach { File(it).delete() }
                        onDone()
                    }
                }) { Text(t("Xoá"), color = ExpenseColor) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("Hủy")) } },
        )
    }
}

private enum class DebtMode { NONE, NEW, REPAY }

/** Mục "Sổ nợ" trong màn hình Thu/Chi. */
@Composable
private fun DebtSection(
    income: Boolean,
    link: DebtLink?,
    mode: DebtMode,
    onMode: (DebtMode) -> Unit,
    person: String,
    onPerson: (String) -> Unit,
    personError: Boolean,
    dueAt: Long?,
    onPickDue: () -> Unit,
    onClearDue: () -> Unit,
    candidates: List<Debt>,
    repayId: Long?,
    onRepay: (Long) -> Unit,
) {
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Handshake, null, tint = c.goldDeep, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(t("Sổ nợ"), style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        if (link != null) {
            val d = link.debt
            Text(
                when {
                    link.paymentId != null && d.direction == DebtDirection.OWED_TO_ME -> t("Đã ghi: {0} trả nợ bạn", d.person)
                    link.paymentId != null -> t("Đã ghi: bạn trả nợ {0}", d.person)
                    d.direction == DebtDirection.OWED_TO_ME -> t("Đã ghi: {0} nợ bạn", d.person)
                    else -> t("Đã ghi: bạn nợ {0}", d.person)
                },
                style = MaterialTheme.typography.bodyLarge, color = c.ink, modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                t("Còn lại {0}", money(d.remaining)) + " · " + t("Sửa số tiền hoặc ngày ở đây thì Sổ nợ cập nhật theo."),
                style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
            )
            return@PremiumCard
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(mode == DebtMode.NONE, { onMode(DebtMode.NONE) }, { Text(t("Không")) })
            FilterChip(mode == DebtMode.NEW, { onMode(DebtMode.NEW) }, { Text(if (income) t("Đi vay") else t("Cho mượn")) })
            if (candidates.isNotEmpty()) {
                FilterChip(mode == DebtMode.REPAY, { onMode(DebtMode.REPAY) }, { Text(if (income) t("Được trả nợ") else t("Trả nợ")) })
            }
        }
        when (mode) {
            DebtMode.NONE -> Text(
                t("Cho mượn là một khoản chi, đi vay là một khoản thu — chọn để ghi luôn vào Sổ nợ."),
                style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 6.dp),
            )
            DebtMode.NEW -> {
                OutlinedTextField(
                    value = person,
                    onValueChange = onPerson,
                    label = { Text(if (income) t("Bạn vay của ai?") else t("Ai mượn tiền?")) },
                    isError = personError,
                    supportingText = if (personError) ({ Text(t("Nhập tên người")) }) else null,
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onPickDue) {
                        Icon(Icons.Default.CalendarMonth, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (dueAt == null) t("Hạn trả") else t("Hạn: {0}", date(dueAt)))
                    }
                    if (dueAt != null) TextButton(onClick = onClearDue) { Text(t("Bỏ hạn trả")) }
                }
                Text(
                    if (income) t("Sẽ ghi vào Sổ nợ: bạn nợ {0}.", person.ifBlank { "…" })
                    else t("Sẽ ghi vào Sổ nợ: {0} nợ bạn.", person.ifBlank { "…" }),
                    style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                )
            }
            DebtMode.REPAY -> Column(Modifier.padding(top = 4.dp)) {
                candidates.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onRepay(d.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = repayId == d.id, onClick = { onRepay(d.id) })
                        Column(Modifier.weight(1f)) {
                            Text(d.person, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                            Text(t("Còn lại {0}", money(d.remaining)), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                        }
                    }
                }
            }
        }
    }
}

/** DatePicker làm việc với mốc 0h UTC; đổi ngày local -> UTC midnight. */
private fun toUtcMidnight(local: Long): Long {
    val l = Calendar.getInstance().apply { timeInMillis = local }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Giữ giờ phút của [current], thay ngày bằng ngày được chọn [utcDate]. */
private fun withDate(current: Long, utcDate: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcDate }
    return Calendar.getInstance().apply {
        timeInMillis = current
        set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}
