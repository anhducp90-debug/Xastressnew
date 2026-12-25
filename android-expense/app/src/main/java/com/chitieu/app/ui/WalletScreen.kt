package com.chitieu.app.ui

import com.chitieu.app.data.walletSummary
import com.chitieu.app.data.Debt
import com.chitieu.app.data.Summary
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Transaction
import com.chitieu.app.data.Transfer
import com.chitieu.app.data.TxType
import com.chitieu.app.data.Wallet
import com.chitieu.app.data.WalletEntry
import com.chitieu.app.data.WalletStat
import com.chitieu.app.data.deleteTransfer
import com.chitieu.app.data.removeWallet
import com.chitieu.app.data.saveWallet
import com.chitieu.app.data.transfer
import com.chitieu.app.data.walletEntries
import com.chitieu.app.data.walletStats
import com.chitieu.app.t
import kotlinx.coroutines.launch

/** Chi tiết một ví: số dư, thu/chi tháng này, thu vào / chi từ / chuyển tiền, lịch sử. */
@Composable
fun WalletScreen(
    repo: Repository,
    walletId: Long,
    refreshKey: Int,
    onBack: () -> Unit,
    onAdd: (TxType, Long) -> Unit,
    onEdit: (Transaction) -> Unit,
    onImage: (String) -> Unit,
) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val external by DataEvents.changes.collectAsState()
    var reload by remember { mutableIntStateOf(0) }
    var stats by remember { mutableStateOf<List<WalletStat>>(emptyList()) }
    var entries by remember { mutableStateOf<List<WalletEntry>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    var transferring by remember { mutableStateOf(false) }
    var deleteMove by remember { mutableStateOf<Transfer?>(null) }
    var period by remember { mutableStateOf<Summary?>(null) }
    var settling by remember { mutableStateOf(false) }
    var debts by remember { mutableStateOf<List<Debt>>(emptyList()) }
    LaunchedEffect(refreshKey, external, reload) {
        stats = repo.walletStats(includeArchived = true)
        entries = repo.walletEntries(walletId)
        period = repo.walletSummary(walletId)
        debts = repo.debts()
    }
    val stat = stats.firstOrNull { it.wallet.id == walletId } ?: return
    val w = stat.wallet
    val names = stats.associate { it.wallet.id to it.wallet }

    LazyColumn(
        Modifier.fillMaxSize().background(c.ivory),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại"), tint = c.ink) }
                Text(w.name, style = MaterialTheme.typography.headlineSmall, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, t("Sửa ví"), tint = c.inkMuted) }
            }
        }
        item {
            val tint = w.tint()
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(tint, Color(0xFF0E2A22).copy(alpha = 0.85f))))
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                        Icon(walletIcon(w.icon), null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(if (w.isDefault) t("Số dư · ví mặc định") else t("Số dư"), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
                    if (w.archived) { Spacer(Modifier.width(8.dp)); Text(t("Đã lưu trữ"), color = Color.White, style = MaterialTheme.typography.labelSmall) }
                }
                Spacer(Modifier.height(8.dp))
                Text(money(stat.balance), color = Color.White, style = MoneyStyle.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(14.dp))
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(t("Thu tháng này"), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                        Text("+" + money(stat.monthIn), color = Color.White, style = MoneyStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(t("Chi tháng này"), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                        Text("−" + money(stat.monthOut), color = Color.White, style = MoneyStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                    }
                }
            }
        }
        if (!w.archived) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WalletAction(t("Thu vào"), Icons.Default.Add, c.income, c.emeraldSoft, Modifier.weight(1f)) { onAdd(TxType.INCOME, w.id) }
                WalletAction(t("Chi từ ví"), Icons.Default.Remove, c.expense, c.expenseSoft, Modifier.weight(1f)) { onAdd(TxType.EXPENSE, w.id) }
                if (stats.count { !it.wallet.archived } >= 2) WalletAction(t("Chuyển"), Icons.Default.SwapHoriz, c.goldDeep, c.goldSoft, Modifier.weight(1f)) { transferring = true }
            }
        }
        period?.let { p ->
            item {
                PremiumCard(Modifier.fillMaxWidth(), onClick = if (w.archived) null else ({ settling = true })) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Default.TaskAlt, c.goldDeep, c.goldSoft)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t("Kỳ của ví · từ {0}", date(p.period.startAt)), style = MaterialTheme.typography.titleSmall, color = c.ink)
                            Text(
                                t("Thu {0} · Chi {1}", money(p.income), money(p.expense)),
                                style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                            )
                        }
                        if (!w.archived) Text(t("Quyết toán"), style = MaterialTheme.typography.labelLarge, color = c.goldDeep)
                    }
                }
            }
        }
        item { SectionHeader(t("Lịch sử ví")) }
        item {
            if (entries.isEmpty()) {
                PremiumCard(Modifier.fillMaxWidth(), padding = 24.dp) {
                    Text(t("Chưa có giao dịch nào trong ví này."), color = c.inkMuted, style = MaterialTheme.typography.bodyMedium)
                }
            } else PremiumCard(Modifier.fillMaxWidth()) {
                entries.forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 76.dp))
                    when (e) {
                        is WalletEntry.Tx -> TxRow(e.tx, onClick = { onEdit(e.tx) }, onImageClick = onImage)
                        is WalletEntry.Move -> TransferRow(e.transfer, e.incoming, names) { deleteMove = e.transfer }
                    }
                }
            }
        }
    }

    if (editing) WalletEditDialog(
        initial = w, onDismiss = { editing = false },
        onSave = { nw, def -> scope.launch { repo.saveWallet(nw, def); editing = false; reload++; DataEvents.bump() } },
        onRemove = { scope.launch { repo.removeWallet(w.id); editing = false; DataEvents.bump(); onBack() } },
    )
    if (transferring) TransferDialog(
        stats.filter { !it.wallet.archived }, w.id, onDismiss = { transferring = false },
        onConfirm = { f, to, amt, note -> scope.launch { repo.transfer(f, to, amt, note); transferring = false; reload++; DataEvents.bump() } },
    )
    if (settling) WalletSettleFlow(
        repo, initialWallet = w.id, debts = debts, lockWallet = true,
        onDismiss = { settling = false }, onSettled = { reload++ },
    )
    deleteMove?.let { m ->
        AlertDialog(
            onDismissRequest = { deleteMove = null },
            title = { Text(t("Xoá lần chuyển tiền này?")) },
            text = { Text(t("{0} từ {1} sang {2}", money(m.amount), names[m.from]?.name ?: "?", names[m.to]?.name ?: "?")) },
            confirmButton = { TextButton(onClick = { scope.launch { repo.deleteTransfer(m.id); deleteMove = null; reload++; DataEvents.bump() } }) { Text(t("Xoá"), color = c.expense) } },
            dismissButton = { TextButton(onClick = { deleteMove = null }) { Text(t("Hủy")) } },
        )
    }
}

@Composable
private fun WalletAction(label: String, icon: ImageVector, fg: Color, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun TransferRow(m: Transfer, incoming: Boolean, names: Map<Long, Wallet>, onClick: () -> Unit) {
    val c = Wimm.colors
    val other = names[if (incoming) m.from else m.to]
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(Icons.Default.SwapHoriz, c.goldDeep, c.goldSoft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (incoming) t("Nhận từ {0}", other?.name ?: "?") else t("Chuyển sang {0}", other?.name ?: "?"),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(listOfNotNull("${time(m.createdAt)} · ${date(m.createdAt)}", m.note.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.inkMuted, maxLines = 1)
        }
        Text((if (incoming) "+" else "−") + money(m.amount), style = MoneyStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = c.goldDeep)
    }
}
