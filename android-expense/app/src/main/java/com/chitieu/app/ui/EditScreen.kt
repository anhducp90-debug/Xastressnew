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

    LaunchedEffect(txId, pendingId) {
        if (txId != null) {
            repo.transaction(txId)?.let {
                original = it
                type = it.type
                amount = minorToAmount(it.amount, currency)
                note = it.note
                createdAt = it.createdAt
                imagePath = it.imagePath
            }
        } else if (pendingId != null) {
            repo.pending(pendingId)?.let {
                type = it.type
                amount = minorToAmount(it.amount, currency)
                note = it.note
                createdAt = it.postedAt
            }
        }
        loaded = true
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
        scope.launch {
            val periodId = original?.periodId ?: repo.currentPeriod().id
            repo.save(
                Transaction(
                    id = original?.id ?: 0,
                    periodId = periodId,
                    type = type,
                    amount = value,
                    note = note.trim(),
                    createdAt = createdAt,
                    imagePath = if (income) null else imagePath,
                )
            )
            pendingId?.let { repo.resolvePending(it) }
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
            PillToggle(listOf(t("Thu"), t("Chi")), if (income) 0 else 1, { type = if (it == 0) TxType.INCOME else TxType.EXPENSE })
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
                placeholder = { Text(if (income) t("VD: Lương tháng 12, thưởng...") else t("VD: Ăn trưa, đổ xăng...")) },
                minLines = 2,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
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
            text = { Text(t("Giao dịch và ảnh đính kèm sẽ bị xoá vĩnh viễn.")) },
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
