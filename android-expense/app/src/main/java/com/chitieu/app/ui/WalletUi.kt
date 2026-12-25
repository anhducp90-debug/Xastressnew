package com.chitieu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.WALLET_COLORS
import com.chitieu.app.data.WALLET_ICONS
import com.chitieu.app.data.WALLET_PRESETS
import com.chitieu.app.data.Wallet
import com.chitieu.app.data.WalletStat
import com.chitieu.app.t

fun walletIcon(key: String): ImageVector = when (key) {
    "card" -> Icons.Default.CreditCard
    "cash" -> Icons.Default.Payments
    "salary" -> Icons.Default.Work
    "savings" -> Icons.Default.Savings
    "gift" -> Icons.Default.CardGiftcard
    "home" -> Icons.Default.Home
    "invest" -> Icons.AutoMirrored.Filled.TrendingUp
    "travel" -> Icons.Default.Flight
    "shop" -> Icons.Default.Storefront
    else -> Icons.Default.AccountBalanceWallet
}

fun Wallet.tint() = Color(color)

/** Huy hiệu tròn của ví. */
@Composable
fun WalletBadge(w: Wallet, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(w.tint().copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(walletIcon(w.icon), null, tint = w.tint(), modifier = Modifier.size((size * 0.52f).dp))
    }
}

// ---------------------------------------------------------------- Dải ví trên Trang chủ

@Composable
fun WalletStrip(stats: List<WalletStat>, onOpen: (Wallet) -> Unit, onAdd: () -> Unit, onTransfer: () -> Unit) {
    val c = Wimm.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Ví của bạn"), style = MaterialTheme.typography.titleLarge, color = c.ink, modifier = Modifier.weight(1f))
            if (stats.size >= 2) {
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onTransfer).padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.SwapHoriz, null, tint = c.emerald, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(t("Chuyển tiền"), style = MaterialTheme.typography.labelLarge, color = c.emerald)
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(stats) { s -> WalletCard(s) { onOpen(s.wallet) } }
            item { AddWalletCard(first = stats.size < 2, onClick = onAdd) }
        }
    }
}

@Composable
private fun WalletCard(s: WalletStat, onClick: () -> Unit) {
    val w = s.wallet
    val tint = w.tint()
    Column(
        Modifier
            .width(164.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.78f).compositeOver(Color(0xFF0E2A22)))))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(walletIcon(w.icon), null, tint = Color.White, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(w.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (w.isDefault) Icon(Icons.Default.Check, t("Ví mặc định"), tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            money(s.balance), color = Color.White, maxLines = 1,
            style = MoneyStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "+" + money(s.monthIn) + "  ·  −" + money(s.monthOut), color = Color.White.copy(alpha = 0.82f),
            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(t("tháng này"), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
    }
}

private fun Color.compositeOver(bg: Color) = Color(
    red * alpha + bg.red * (1 - alpha), green * alpha + bg.green * (1 - alpha), blue * alpha + bg.blue * (1 - alpha), 1f,
)

@Composable
private fun AddWalletCard(first: Boolean, onClick: () -> Unit) {
    val c = Wimm.colors
    Column(
        Modifier
            .width(if (first) 196.dp else 120.dp)
            .height(124.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.5.dp, c.outline, RoundedCornerShape(20.dp))
            .background(c.card)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(c.emeraldSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, null, tint = c.emerald, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(t("Thêm ví"), style = MaterialTheme.typography.titleSmall, color = c.ink)
        if (first) Text(t("Tách tiền theo nguồn: Lương, Tiền mặt, Thẻ…"), style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
    }
}

// ---------------------------------------------------------------- Chọn ví (một chạm)

@Composable
fun WalletPicker(wallets: List<Wallet>, selected: Long, onSelect: (Long) -> Unit, modifier: Modifier = Modifier) {
    val c = Wimm.colors
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        wallets.forEach { w ->
            val on = w.id == selected
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) w.tint() else c.card)
                    .border(1.dp, if (on) Color.Transparent else c.outline, RoundedCornerShape(50))
                    .clickable { onSelect(w.id) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(walletIcon(w.icon), null, tint = if (on) Color.White else w.tint(), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(w.name, color = if (on) Color.White else c.ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** Nhãn ví nhỏ trong danh sách giao dịch. */
@Composable
fun WalletTag(w: Wallet) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(w.tint()))
        Spacer(Modifier.width(4.dp))
        Text(w.name, style = MaterialTheme.typography.bodySmall, color = Wimm.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- Tạo / sửa ví

@Composable
fun WalletEditDialog(
    initial: Wallet?,
    onDismiss: () -> Unit,
    onSave: (Wallet, makeDefault: Boolean) -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val c = Wimm.colors
    val cur = AppSettings.currency
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var icon by remember { mutableStateOf(initial?.icon ?: "wallet") }
    var color by remember { mutableStateOf(initial?.color ?: WALLET_COLORS[1]) }
    var amount by remember { mutableStateOf(initial?.initial?.takeIf { it != 0L }?.let { minorToAmount(it, cur) } ?: "") }
    var makeDefault by remember { mutableStateOf(initial?.isDefault ?: false) }
    var confirmRemove by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) t("Thêm ví") else t("Sửa ví")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (initial == null) {
                    Text(t("Chọn nhanh"), style = MaterialTheme.typography.labelLarge, color = c.inkMuted)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WALLET_PRESETS.forEach { p ->
                            val label = t(p.nameKey)
                            val on = name == label
                            Row(
                                Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(p.color) else c.card)
                                    .border(1.dp, if (on) Color.Transparent else c.outline, RoundedCornerShape(50))
                                    .clickable { name = label; icon = p.icon; color = p.color }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(walletIcon(p.icon), null, tint = if (on) Color.White else Color(p.color), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) Color.White else c.ink)
                            }
                        }
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text(t("Tên ví")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WALLET_ICONS.forEach { k ->
                        val on = k == icon
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (on) Color(color) else c.card)
                                .border(1.dp, if (on) Color.Transparent else c.outline, CircleShape).clickable { icon = k },
                            contentAlignment = Alignment.Center,
                        ) { Icon(walletIcon(k), null, tint = if (on) Color.White else c.inkMuted, modifier = Modifier.size(20.dp)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WALLET_COLORS.forEach { col ->
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(Color(col))
                                .border(if (col == color) 3.dp else 0.dp, if (col == color) c.ink else Color.Transparent, CircleShape)
                                .clickable { color = col },
                        )
                    }
                }
                OutlinedTextField(
                    amount, { amount = cleanAmountInput(it, cur) },
                    label = { Text(t("Số dư hiện có ({0})", cur.symbol)) },
                    supportingText = { Text(t("Số tiền đang có trong ví lúc bắt đầu theo dõi")) },
                    singleLine = true, visualTransformation = AmountTransformation(cur),
                    keyboardOptions = KeyboardOptions(keyboardType = if (cur.decimals > 0) KeyboardType.Decimal else KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t("Ví mặc định"), style = MaterialTheme.typography.bodyLarge)
                        Text(t("Dùng khi bạn không chọn ví (thêm nhanh, nói, sổ nợ)"), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                    }
                    Switch(makeDefault, { makeDefault = it }, enabled = initial?.isDefault != true)
                }
                if (onRemove != null && initial?.isDefault != true) {
                    TextButton(onClick = { confirmRemove = true }) { Text(t("Xoá ví"), color = c.expense) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    (initial ?: Wallet(name = "")).copy(name = name.trim().ifBlank { t("Ví mới") }, icon = icon, color = color, initial = amountToMinor(amount) ?: 0),
                    makeDefault,
                )
            }) { Text(t("Lưu")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Hủy")) } },
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text(t("Xoá ví \"{0}\"?", initial?.name ?: "")) },
        text = { Text(t("Ví đã có giao dịch sẽ được lưu trữ: ẩn khỏi danh sách nhưng lịch sử thu chi vẫn giữ nguyên.")) },
        confirmButton = { TextButton(onClick = { confirmRemove = false; onRemove?.invoke() }) { Text(t("Xoá"), color = c.expense) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(t("Hủy")) } },
    )
}

// ---------------------------------------------------------------- Chuyển tiền giữa các ví

@Composable
fun TransferDialog(wallets: List<WalletStat>, fromId: Long?, onDismiss: () -> Unit, onConfirm: (from: Long, to: Long, amount: Long, note: String) -> Unit) {
    val c = Wimm.colors
    val cur = AppSettings.currency
    var from by remember { mutableStateOf(fromId ?: wallets.first().wallet.id) }
    var to by remember { mutableStateOf(wallets.first { it.wallet.id != from }.wallet.id) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val list = wallets.map { it.wallet }
    val fromBal = wallets.firstOrNull { it.wallet.id == from }?.balance ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Chuyển tiền giữa các ví")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Từ ví"), style = MaterialTheme.typography.labelLarge, color = c.inkMuted)
                WalletPicker(list, from, { from = it; if (to == it) to = list.first { w -> w.id != it }.id })
                Text(t("Đang có {0}", money(fromBal)), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    IconButton(onClick = { val f = from; from = to; to = f }) { Icon(Icons.Default.SwapVert, t("Đổi chiều"), tint = c.emerald) }
                }
                Text(t("Sang ví"), style = MaterialTheme.typography.labelLarge, color = c.inkMuted)
                WalletPicker(list.filter { it.id != from }, to, { to = it })
                OutlinedTextField(
                    amount, { amount = cleanAmountInput(it, cur); error = null },
                    label = { Text(t("Số tiền ({0})", cur.symbol)) }, singleLine = true, isError = error != null,
                    supportingText = error?.let { e -> { Text(e) } },
                    visualTransformation = AmountTransformation(cur),
                    keyboardOptions = KeyboardOptions(keyboardType = if (cur.decimals > 0) KeyboardType.Decimal else KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(note, { note = it }, label = { Text(t("Ghi chú (không bắt buộc)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(t("Chuyển tiền không tính là thu hay chi."), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = amountToMinor(amount)
                if (v == null || v <= 0) error = t("Nhập số tiền lớn hơn 0") else onConfirm(from, to, v, note)
            }) { Text(t("Chuyển")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Hủy")) } },
    )
}
