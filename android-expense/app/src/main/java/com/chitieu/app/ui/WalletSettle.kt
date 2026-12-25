package com.chitieu.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.Debt
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Summary
import com.chitieu.app.data.Wallet
import com.chitieu.app.data.walletSummary
import com.chitieu.app.data.wallets
import com.chitieu.app.t
import kotlinx.coroutines.launch

/**
 * Quyết toán theo ví: mỗi ví có kỳ riêng. Chọn ví → xem kỳ của ví (thu, chi, chuyển ví, còn lại) →
 * chuyển số dư/nợ sang kỳ sau hoặc bắt đầu lại từ 0. Các ví khác không bị ảnh hưởng.
 * [initialWallet] = 0: chọn sẵn ví mặc định; [lockWallet] = chỉ quyết toán đúng ví đó (màn chi tiết ví).
 */
@Composable
fun WalletSettleFlow(
    repo: Repository,
    initialWallet: Long,
    debts: List<Debt>,
    onDismiss: () -> Unit,
    onSettled: () -> Unit,
    lockWallet: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var wallets by remember { mutableStateOf<List<Wallet>>(emptyList()) }
    var selected by remember { mutableLongStateOf(initialWallet) }
    var summary by remember { mutableStateOf<Summary?>(null) }
    var result by remember { mutableStateOf<Triple<Wallet?, Summary, Boolean>?>(null) }
    LaunchedEffect(Unit) {
        wallets = repo.wallets()
        if (selected == 0L) selected = wallets.firstOrNull { it.isDefault }?.id ?: wallets.firstOrNull()?.id ?: 0
    }
    LaunchedEffect(selected) { if (selected != 0L) summary = repo.walletSummary(selected) }
    val wallet = wallets.firstOrNull { it.id == selected }

    val res = result
    if (res != null) {
        val (w, s, carry) = res
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
            title = { Text(if (w != null && wallets.size > 1) t("Đã quyết toán ví {0}", w.name) else t("Đã quyết toán")) },
            text = {
                Text(
                    when {
                        carry && s.balance < 0 -> t("Đã ghi nợ {0} sang kỳ mới.", money(-s.balance))
                        carry && s.balance > 0 -> t("Đã chuyển số dư {0} sang kỳ mới.", money(s.balance))
                        else -> t("Kỳ mới bắt đầu từ {0}.", money(0))
                    }
                )
            },
        )
        return
    }
    val s = summary ?: return
    if (s.period.walletId != 0L && s.period.walletId != selected) return // đang tải ví vừa chọn
    SettleDialog(
        summary = s,
        debts = debts,
        onDismiss = onDismiss,
        title = if (wallet != null && wallets.size > 1) t("Quyết toán ví {0}", wallet.name) else t("Quyết toán kỳ này"),
        header = {
            if (wallets.size > 1 && !lockWallet) {
                Text(t("Chọn ví cần quyết toán"), style = MaterialTheme.typography.labelLarge, color = Wimm.colors.inkMuted)
                Spacer(Modifier.height(6.dp))
                WalletPicker(wallets, selected, { selected = it })
                Spacer(Modifier.height(4.dp))
                Text(t("Chỉ ví này được chốt kỳ, các ví khác giữ nguyên."), style = MaterialTheme.typography.bodySmall, color = Wimm.colors.inkMuted)
                Spacer(Modifier.height(10.dp))
            }
        },
        onConfirm = { carry ->
            scope.launch {
                val done = repo.settle(carry, selected)
                DataEvents.bump()
                result = Triple(wallet, done, carry)
                onSettled()
            }
        },
    )
}
