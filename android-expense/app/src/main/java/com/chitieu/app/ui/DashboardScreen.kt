package com.chitieu.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.Pending
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Summary
import com.chitieu.app.data.Transaction
import com.chitieu.app.data.TxType
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    repo: Repository,
    refreshKey: Int,
    onRefresh: () -> Unit,
    onAdd: (TxType) -> Unit,
    onEdit: (Transaction) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onPending: (Pending) -> Unit,
    onImage: (String) -> Unit,
) {
    var summary by remember { mutableStateOf<Summary?>(null) }
    var txs by remember { mutableStateOf<List<Transaction>>(emptyList()) }
    var pendings by remember { mutableStateOf<List<Pending>>(emptyList()) }
    val external by DataEvents.changes.collectAsState()
    var filter by rememberSaveable { mutableStateOf<TxType?>(null) }
    var showSettle by remember { mutableStateOf(false) }
    var settledResult by remember { mutableStateOf<Pair<Summary, Boolean>?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshKey, external) {
        val p = repo.currentPeriod()
        summary = repo.summary(p)
        txs = repo.transactions(p.id)
        pendings = repo.pendings()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("WIMM", fontWeight = FontWeight.Bold)
                        Text(
                            "Where is my money",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onHistory) {
                        Icon(Icons.Default.History, contentDescription = "Lịch sử quyết toán")
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Cài đặt")
                    }
                },
            )
        },
    ) { padding ->
        val s = summary
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                if (s != null) SummaryCard(s)
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onAdd(TxType.INCOME) },
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = IncomeColor),
                    ) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Thu")
                    }
                    Button(
                        onClick = { onAdd(TxType.EXPENSE) },
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ExpenseColor),
                    ) {
                        Icon(Icons.Default.Remove, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Chi")
                    }
                    FilledTonalButton(
                        onClick = { showSettle = true },
                        modifier = Modifier.weight(1.3f).height(52.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(Icons.Default.TaskAlt, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Quyết toán", maxLines = 1)
                    }
                }
            }
            if (pendings.isNotEmpty()) {
                item {
                    PendingCard(
                        pendings,
                        onOpen = onPending,
                        onAccept = { p -> scope.launch { repo.acceptPending(p); onRefresh() } },
                        onDismiss = { p -> scope.launch { repo.resolvePending(p.id); onRefresh() } },
                    )
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(filter == null, { filter = null }, label = { Text("Tất cả") })
                    FilterChip(filter == TxType.INCOME, { filter = TxType.INCOME }, label = { Text("Thu") })
                    FilterChip(filter == TxType.EXPENSE, { filter = TxType.EXPENSE }, label = { Text("Chi") })
                }
            }
            val shown = if (filter == null) txs else txs.filter { it.type == filter }
            if (shown.isEmpty()) {
                item {
                    Text(
                        "Chưa có giao dịch nào trong kỳ này.\nBấm \"Thu\" hoặc \"Chi\" để thêm.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }
            items(shown, key = { it.id }) { tx ->
                TxRow(tx, onClick = { onEdit(tx) }, onImageClick = onImage)
                HorizontalDivider(Modifier.padding(start = 68.dp))
            }
        }
    }

    if (showSettle && summary != null) {
        SettleDialog(
            summary = summary!!,
            onDismiss = { showSettle = false },
            onConfirm = { carry ->
                showSettle = false
                scope.launch {
                    val result = repo.settle(carry)
                    settledResult = result to carry
                    onRefresh()
                }
            },
        )
    }

    settledResult?.let { (s, carry) ->
        AlertDialog(
            onDismissRequest = { settledResult = null },
            confirmButton = { TextButton(onClick = { settledResult = null }) { Text("OK") } },
            title = { Text("Đã quyết toán") },
            text = {
                Text(
                    when {
                        carry && s.balance < 0 -> "Đã ghi nợ ${money(-s.balance)} sang kỳ mới."
                        carry && s.balance > 0 -> "Đã chuyển số dư ${money(s.balance)} sang kỳ mới."
                        else -> "Kỳ mới bắt đầu từ 0 đ."
                    }
                )
            },
        )
    }
}

@Composable
private fun PendingCard(
    items: List<Pending>,
    onOpen: (Pending) -> Unit,
    onAccept: (Pending) -> Unit,
    onDismiss: (Pending) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.NotificationsActive, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Phát hiện từ thông báo (${items.size})", fontWeight = FontWeight.SemiBold)
            }
            Text(
                "Bấm ✓ để thêm, ✕ để bỏ qua, hoặc chạm vào để sửa trước khi thêm.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            items.forEach { p ->
                val income = p.type == TxType.INCOME
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (income) "+" else "-") + money(p.amount),
                            color = if (income) IncomeColor else ExpenseColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(p.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${p.appLabel} · ${dateTime(p.postedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onAccept(p) }) { Icon(Icons.Default.Check, "Thêm", tint = IncomeColor) }
                    IconButton(onClick = { onDismiss(p) }) { Icon(Icons.Default.Close, "Bỏ qua") }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(s: Summary) {
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                "Kỳ hiện tại · từ ${date(s.period.startAt)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            Text("Số tiền còn lại", style = MaterialTheme.typography.bodyMedium)
            Text(
                money(s.balance),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = if (s.balance < 0) ExpenseColor else MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (s.balance < 0) {
                Text("Đang âm (nợ)", color = ExpenseColor, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            if (s.period.carryIn != 0L) {
                SummaryLine(
                    if (s.period.carryIn < 0) "Nợ kỳ trước" else "Dư kỳ trước",
                    signedMoney(s.period.carryIn),
                    if (s.period.carryIn < 0) ExpenseColor else IncomeColor,
                )
            }
            SummaryLine("Tổng thu", money(s.income), IncomeColor)
            SummaryLine("Tổng chi", money(s.expense), ExpenseColor)
        }
    }
}

@Composable
private fun SettleDialog(summary: Summary, onDismiss: () -> Unit, onConfirm: (carry: Boolean) -> Unit) {
    val b = summary.balance
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quyết toán kỳ này") },
        text = {
            Column {
                Text(
                    "Từ ${date(summary.period.startAt)} đến hôm nay",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (summary.period.carryIn != 0L) {
                    SummaryLine(
                        if (summary.period.carryIn < 0) "Nợ kỳ trước" else "Dư kỳ trước",
                        signedMoney(summary.period.carryIn),
                    )
                }
                SummaryLine("Tổng thu", money(summary.income), IncomeColor)
                SummaryLine("Tổng chi", money(summary.expense), ExpenseColor)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SummaryLine(
                    if (b < 0) "Còn lại (âm)" else "Còn lại",
                    money(b),
                    if (b < 0) ExpenseColor else IncomeColor,
                    bold = true,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        b < 0 -> "Bạn có muốn ghi nợ ${money(-b)} sang kỳ sau không?"
                        b > 0 -> "Bạn có muốn chuyển số dư ${money(b)} sang kỳ sau không?"
                        else -> "Số dư bằng 0. Kỳ sau sẽ bắt đầu từ 0 đ."
                    }
                )
                Spacer(Modifier.height(16.dp))
                if (b != 0L) {
                    Button(onClick = { onConfirm(true) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (b < 0) "Có, ghi nợ sang kỳ sau" else "Có, chuyển sang kỳ sau")
                    }
                    OutlinedButton(onClick = { onConfirm(false) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Không, bắt đầu lại từ 0")
                    }
                } else {
                    Button(onClick = { onConfirm(false) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Quyết toán")
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onDismiss) { Text("Hủy") }
                }
            }
        },
        confirmButton = {},
    )
}
