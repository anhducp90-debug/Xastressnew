package com.chitieu.app.ui

import com.chitieu.app.t
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.Debt
import com.chitieu.app.data.DebtDirection
import com.chitieu.app.data.DebtPayment
import com.chitieu.app.data.Repository
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

// ============================================================ Danh sách

@Composable
fun DebtListScreen(repo: Repository, refreshKey: Int, onAdd: () -> Unit, onOpen: (Debt) -> Unit, onBack: (() -> Unit)? = null) {
    val c = Wimm.colors
    val external by DataEvents.changes.collectAsState()
    var debts by remember { mutableStateOf<List<Debt>?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(refreshKey, external) { debts = repo.debts() }

    val all = debts ?: emptyList()
    val owedToMe = all.filter { it.direction == DebtDirection.OWED_TO_ME }
    val iOwe = all.filter { it.direction == DebtDirection.I_OWE }
    val overdue = all.count { it.overdue() }

    LazyColumn(
        Modifier.fillMaxSize().background(c.ivory),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding().padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại"), tint = c.ink) }
                    Column(Modifier.weight(1f)) {
                        Text(t("Sổ nợ"), style = MaterialTheme.typography.headlineMedium, color = c.ink)
                        Text(t("Ai nợ bạn, bạn nợ ai, hạn trả"), style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
                    }
                    Button(
                        onClick = onAdd,
                        colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(t("Thêm"))
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DebtTotalCard(
                    t("Người khác nợ bạn"), owedToMe.sumOf { it.remaining }, c.income, c.emeraldSoft,
                    owedToMe.count { !it.settled }, Modifier.weight(1f),
                )
                DebtTotalCard(
                    t("Bạn đang nợ"), iOwe.sumOf { it.remaining }, c.expense, c.expenseSoft,
                    iOwe.count { !it.settled }, Modifier.weight(1f),
                )
            }
        }
        if (overdue > 0) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.expenseSoft).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.EventBusy, null, tint = c.expense)
                    Spacer(Modifier.width(8.dp))
                    Text(t("{0} khoản đã quá hạn trả", overdue), color = c.expense, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            PillToggle(listOf(t("Họ nợ tôi"), t("Tôi nợ")), tab, { tab = it })
        }
        val list = (if (tab == 0) owedToMe else iOwe).filter { showSettled || !it.settled }
        if (debts != null && list.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconBadge(Icons.Default.Handshake, c.goldDeep, c.goldSoft, 56.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (tab == 0) t("Không ai đang nợ bạn") else t("Bạn không nợ ai"),
                        style = MaterialTheme.typography.titleMedium, color = c.ink,
                    )
                    Text(t("Bấm \"Thêm\" để ghi một khoản nợ mới."), style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
                }
            }
        }
        items(list, key = { it.id }) { d -> DebtCard(d) { onOpen(d) } }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showSettled = !showSettled }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("Hiện cả khoản đã trả xong"), style = MaterialTheme.typography.bodyMedium, color = c.inkMuted, modifier = Modifier.weight(1f))
                Switch(showSettled, { showSettled = it })
            }
        }
    }
}

@Composable
private fun DebtTotalCard(label: String, amount: Long, color: Color, bg: Color, count: Int, modifier: Modifier) {
    val c = Wimm.colors
    PremiumCard(modifier, padding = 16.dp) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
        Text(money(amount), style = MoneyStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold), color = color, maxLines = 1)
        Text(t("{0} khoản", count), style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
    }
}

@Composable
fun DebtCard(d: Debt, onClick: () -> Unit) {
    val c = Wimm.colors
    val owedToMe = d.direction == DebtDirection.OWED_TO_ME
    val accent = if (owedToMe) c.income else c.expense
    PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (owedToMe) c.emeraldSoft else c.expenseSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(d.person.trim().take(1).uppercase(), color = accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.person, style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(dueText(d), style = MaterialTheme.typography.bodySmall, color = if (d.overdue()) c.expense else c.inkMuted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (d.settled) t("Đã xong") else money(d.remaining),
                    style = MoneyStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    color = if (d.settled) c.inkMuted else accent,
                )
                Text(t("còn lại"), style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        DebtProgress(d)
    }
}

@Composable
private fun DebtProgress(d: Debt) {
    val c = Wimm.colors
    val frac = if (d.amount == 0L) 0f else (d.paid.toFloat() / d.amount).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.outline)) {
        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(c.gold))
    }
    Spacer(Modifier.height(6.dp))
    Text(
        t("Đã trả {0} / {1}", money(d.paid), money(d.amount)),
        style = MaterialTheme.typography.labelMedium, color = c.inkMuted,
    )
}

private fun dueText(d: Debt): String {
    val due = d.dueAt ?: return if (d.settled) t("Đã trả hết") else t("Không có hạn trả")
    if (d.settled) return t("Đã trả hết")
    val days = TimeUnit.MILLISECONDS.toDays(startOfDay(due) - startOfDay(System.currentTimeMillis()))
    return when {
        days < 0 -> t("Quá hạn {0} ngày · hạn {1}", -days, date(due))
        days == 0L -> t("Đến hạn hôm nay")
        days == 1L -> t("Đến hạn ngày mai")
        else -> t("Hạn {0} · còn {1} ngày", date(due), days)
    }
}

private fun startOfDay(ms: Long) = Calendar.getInstance().apply {
    timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

// ============================================================ Thêm / sửa

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtEditScreen(repo: Repository, debtId: Long?, onDone: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val currency = AppSettings.currency
    var original by remember { mutableStateOf<Debt?>(null) }
    var direction by remember { mutableStateOf(DebtDirection.OWED_TO_ME) }
    var person by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var dueAt by remember { mutableStateOf<Long?>(null) }
    var record by remember { mutableStateOf(true) }
    var pickDate by remember { mutableStateOf<String?>(null) } // "created" | "due"
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(debtId) {
        if (debtId != null) repo.debt(debtId)?.let {
            original = it; direction = it.direction; person = it.person
            amount = minorToAmount(it.amount, currency); note = it.note; createdAt = it.createdAt; dueAt = it.dueAt
        }
    }
    BackHandler { onDone() }

    Scaffold(
        containerColor = c.ivory,
        topBar = {
            TopAppBar(
                title = { Text(if (debtId == null) t("Thêm khoản nợ") else t("Sửa khoản nợ")) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) } },
                actions = {
                    if (debtId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, t("Xoá")) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ivory),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PillToggle(
                listOf(t("Người khác nợ tôi"), t("Tôi nợ người khác")),
                direction.ordinal,
                { direction = DebtDirection.entries[it] },
            )
            PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp) {
                OutlinedTextField(
                    person, { person = it; error = null },
                    label = { Text(if (direction == DebtDirection.OWED_TO_ME) t("Ai nợ bạn?") else t("Bạn nợ ai?")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    amount, { amount = cleanAmountInput(it, currency); error = null },
                    label = { Text(t("Số tiền ({0})", currency.symbol)) },
                    singleLine = true,
                    textStyle = MoneyStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.ink),
                    visualTransformation = AmountTransformation(currency),
                    keyboardOptions = KeyboardOptions(keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(note, { note = it }, label = { Text(t("Ghi chú (không bắt buộc)")) }, modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickDate = "created" }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("Ngày: {0}", date(createdAt)), maxLines = 1)
                }
                OutlinedButton(onClick = { pickDate = "due" }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.EventBusy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(dueAt?.let { t("Hạn: {0}", date(it)) } ?: t("Hạn trả"), maxLines = 1)
                }
            }
            if (dueAt != null) {
                TextButton(onClick = { dueAt = null }) { Text(t("Bỏ hạn trả")) }
            }
            if (debtId == null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.goldSoft)
                        .clickable { record = !record }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(record, { record = it })
                    Text(
                        if (direction == DebtDirection.OWED_TO_ME)
                            t("Ghi một khoản CHI vào kỳ hiện tại (tiền cho mượn đã ra khỏi ví)")
                        else t("Ghi một khoản THU vào kỳ hiện tại (tiền vay đã vào ví)"),
                        style = MaterialTheme.typography.bodyMedium, color = c.goldDeep,
                    )
                }
            }
            error?.let { Text(it, color = c.expense) }
            Button(
                onClick = {
                    val v = amountToMinor(amount)
                    when {
                        person.isBlank() -> error = t("Nhập tên người")
                        v == null || v <= 0 -> error = t("Nhập số tiền lớn hơn 0")
                        else -> scope.launch {
                            repo.saveDebt(
                                Debt(
                                    id = original?.id ?: 0, direction = direction, person = person.trim(), amount = v,
                                    note = note.trim(), createdAt = createdAt, dueAt = dueAt,
                                ),
                                recordTransaction = debtId == null && record,
                            )
                            DataEvents.bump()
                            onDone()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
            ) { Text(t("Lưu")) }
        }
    }

    pickDate?.let { which ->
        val initial = if (which == "due") dueAt ?: System.currentTimeMillis() else createdAt
        DatePickerDialogFor(initial, onDismiss = { pickDate = null }) { picked ->
            if (which == "due") dueAt = endOfDay(picked) else createdAt = picked
            pickDate = null
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("Xoá khoản nợ?")) },
            text = { Text(t("Khoản nợ và lịch sử trả nợ sẽ bị xoá. Các khoản thu/chi đã ghi vào kỳ vẫn giữ nguyên.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { original?.let { repo.deleteDebt(it.id) }; DataEvents.bump(); onDone() }
                }) { Text(t("Xoá"), color = c.expense) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("Hủy")) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialogFor(initial: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val l = Calendar.getInstance().apply { timeInMillis = initial }
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
    val state = rememberDatePickerState(initialSelectedDateMillis = utc)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { sel ->
                    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = sel }
                    onPicked(Calendar.getInstance().apply {
                        timeInMillis = initial
                        set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH))
                    }.timeInMillis)
                } ?: onDismiss()
            }) { Text(t("Chọn")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Hủy")) } },
    ) { DatePicker(state) }
}

private fun endOfDay(ms: Long) = Calendar.getInstance().apply {
    timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 0)
}.timeInMillis

// ============================================================ Chi tiết

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtDetailScreen(repo: Repository, debtId: Long, refreshKey: Int, onBack: () -> Unit, onEdit: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    var debt by remember { mutableStateOf<Debt?>(null) }
    var payments by remember { mutableStateOf<List<DebtPayment>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var showPay by remember { mutableStateOf(false) }
    var deletePayment by remember { mutableStateOf<DebtPayment?>(null) }
    LaunchedEffect(debtId, refreshKey, reload) {
        debt = repo.debt(debtId)
        payments = repo.payments(debtId)
    }
    Scaffold(
        containerColor = c.ivory,
        topBar = {
            TopAppBar(
                title = { Text(t("Chi tiết khoản nợ")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) } },
                actions = { IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, t("Sửa")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ivory),
            )
        },
    ) { padding ->
        val d = debt ?: return@Scaffold
        val owedToMe = d.direction == DebtDirection.OWED_TO_ME
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                PremiumCard(Modifier.fillMaxWidth(), padding = 20.dp) {
                    Text(
                        if (owedToMe) t("{0} nợ bạn", d.person) else t("Bạn nợ {0}", d.person),
                        style = MaterialTheme.typography.titleMedium, color = c.inkMuted,
                    )
                    Text(
                        if (d.settled) t("Đã trả hết") else money(d.remaining),
                        style = MoneyStyle.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold),
                        color = if (d.settled) c.income else if (owedToMe) c.income else c.expense,
                    )
                    Text(dueText(d), style = MaterialTheme.typography.bodyMedium, color = if (d.overdue()) c.expense else c.inkMuted)
                    Spacer(Modifier.height(14.dp))
                    DebtProgress(d)
                    if (d.note.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(d.note, style = MaterialTheme.typography.bodyMedium, color = c.ink)
                    }
                    Text(t("Ngày phát sinh: {0}", date(d.createdAt)), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                }
            }
            if (!d.settled) {
                item {
                    Button(
                        onClick = { showPay = true },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                    ) { Text(if (owedToMe) t("Ghi nhận {0} trả tiền", d.person) else t("Ghi nhận bạn đã trả")) }
                }
            }
            item { SectionHeader(t("Lịch sử trả nợ")) }
            if (payments.isEmpty()) item { Muted(t("Chưa có lần trả nào.")) }
            item {
                if (payments.isNotEmpty()) PremiumCard(Modifier.fillMaxWidth()) {
                    payments.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 16.dp))
                        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(money(p.amount), style = MoneyStyle.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), color = c.ink)
                                Text(
                                    dateTime(p.paidAt) + (p.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                                )
                            }
                            IconButton(onClick = { deletePayment = p }) { Icon(Icons.Default.Close, t("Xoá lần trả"), tint = c.inkMuted) }
                        }
                    }
                }
            }
        }
        if (showPay) PaymentDialog(d, onDismiss = { showPay = false }) { amount, note, record ->
            showPay = false
            scope.launch {
                repo.addPayment(d, amount, System.currentTimeMillis(), note, record)
                DataEvents.bump()
                reload++
            }
        }
        deletePayment?.let { p ->
            AlertDialog(
                onDismissRequest = { deletePayment = null },
                title = { Text(t("Xoá lần trả {0}?", money(p.amount))) },
                text = { Text(t("Khoản thu/chi đã ghi vào kỳ (nếu có) không bị xoá, hãy xoá riêng nếu cần.")) },
                confirmButton = {
                    TextButton(onClick = {
                        deletePayment = null
                        scope.launch { repo.deletePayment(p.id); DataEvents.bump(); reload++ }
                    }) { Text(t("Xoá"), color = c.expense) }
                },
                dismissButton = { TextButton(onClick = { deletePayment = null }) { Text(t("Hủy")) } },
            )
        }
    }
}

@Composable
private fun PaymentDialog(d: Debt, onDismiss: () -> Unit, onConfirm: (Long, String, Boolean) -> Unit) {
    val c = Wimm.colors
    val currency = AppSettings.currency
    var amount by remember { mutableStateOf(minorToAmount(d.remaining, currency)) }
    var note by remember { mutableStateOf("") }
    var record by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    val owedToMe = d.direction == DebtDirection.OWED_TO_ME
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (owedToMe) t("{0} trả tiền", d.person) else t("Bạn trả {0}", d.person)) },
        text = {
            Column {
                OutlinedTextField(
                    amount, { amount = cleanAmountInput(it, currency); error = false },
                    label = { Text(t("Số tiền ({0})", currency.symbol)) },
                    isError = error,
                    supportingText = { Text(t("Còn lại {0}", money(d.remaining))) },
                    singleLine = true,
                    textStyle = MoneyStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = c.ink),
                    visualTransformation = AmountTransformation(currency),
                    keyboardOptions = KeyboardOptions(keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number),
                )
                OutlinedTextField(note, { note = it }, label = { Text(t("Ghi chú")) }, singleLine = true)
                Row(
                    Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable { record = !record },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(record, { record = it })
                    Text(
                        if (owedToMe) t("Ghi một khoản THU vào kỳ hiện tại") else t("Ghi một khoản CHI vào kỳ hiện tại"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = amountToMinor(amount)
                if (v == null || v <= 0) error = true else onConfirm(v, note.trim(), record)
            }) { Text(t("Lưu")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Hủy")) } },
    )
}
