package com.chitieu.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.chitieu.app.I18n
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.Debt
import com.chitieu.app.data.DebtAction
import com.chitieu.app.data.DebtDetector
import com.chitieu.app.data.DebtDirection
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Transaction
import com.chitieu.app.data.TxType
import com.chitieu.app.data.VoiceParser
import com.chitieu.app.data.wallets
import com.chitieu.app.t
import kotlinx.coroutines.launch

/** Dữ liệu điền sẵn cho màn hình Thu/Chi (từ giọng nói). */
data class VoicePrefill(val type: TxType, val amount: Long?, val note: String, val createdAt: Long, val walletId: Long = 0)

/** Mã ngôn ngữ cho bộ nhận dạng giọng nói, theo ngôn ngữ của app. */
private fun speechLanguage(): String = when (I18n.lang) {
    "vi" -> "vi-VN"
    "ru" -> "ru-RU"
    else -> I18n.locale.takeIf { it.country.isNotBlank() }?.toLanguageTag() ?: "en-US"
}

/**
 * Mở bộ nhận dạng giọng nói của điện thoại (Google…). WIMM không cần quyền micro hay Internet:
 * việc thu âm và chuyển thành chữ do ứng dụng nhận dạng của hệ thống đảm nhận.
 * Trả về hàm để bắt đầu nghe.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
        }
    }
    return {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage())
            putExtra(RecognizerIntent.EXTRA_PROMPT, t("Nói: “Chi 3000 rub mua quần áo”"))
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            launcher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, t("Điện thoại chưa có ứng dụng nhận dạng giọng nói (VD Google). Hãy cài hoặc bật nó trong Cài đặt."), Toast.LENGTH_LONG).show()
        }
    }
}

/** Mô tả hành động sổ nợ cho người dùng. */
private fun debtLine(action: DebtAction, type: TxType, debts: List<Debt>): String? = when (action) {
    DebtAction.None -> null
    is DebtAction.NewDebt -> if (DebtDetector.directionFor(type, repay = false) == DebtDirection.OWED_TO_ME)
        t("Sẽ ghi vào Sổ nợ: {0} nợ bạn.", action.person) else t("Sẽ ghi vào Sổ nợ: bạn nợ {0}.", action.person)
    is DebtAction.Repay -> debts.firstOrNull { it.id == action.debtId }?.let { d ->
        if (d.direction == DebtDirection.OWED_TO_ME) t("Sổ nợ: {0} trả nợ bạn", d.person) else t("Sổ nợ: bạn trả nợ {0}", d.person)
    }
}

/**
 * Hộp xác nhận sau khi nói: hiện điều WIMM nghe và hiểu được.
 * Lưu = ghi ngay (kể cả Sổ nợ); Sửa = mở màn hình Thu/Chi điền sẵn; Nói lại.
 */
@Composable
fun VoiceConfirmDialog(
    repo: Repository,
    transcript: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onEdit: (VoicePrefill) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val parsed = remember(transcript) { VoiceParser.parse(transcript) }
    var type by remember(transcript) { mutableStateOf(parsed.type) }
    var debts by remember { mutableStateOf<List<Debt>>(emptyList()) }
    var wallets by remember { mutableStateOf<List<com.chitieu.app.data.Wallet>>(emptyList()) }
    var walletId by remember(transcript) { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        debts = repo.openDebts()
        wallets = repo.wallets()
        // nói tên ví ("…từ tiền mặt") thì chọn ví đó, không thì ví mặc định
        walletId = com.chitieu.app.data.findWalletMention(transcript, wallets)?.id ?: wallets.firstOrNull { it.isDefault }?.id ?: 0
    }
    val app = AppSettings.currency
    val note = parsed.note.let { n ->
        val cur = parsed.currency
        if (cur != null && cur != app.code) "$n ($cur)".trim() else n
    }
    val createdAt = System.currentTimeMillis() - parsed.daysAgo * 86_400_000L
    val action = type?.let { DebtDetector.detect(it, parsed.amount ?: 0, "$note ${parsed.transcript}", debts, strict = false) } ?: DebtAction.None
    val c = Wimm.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Mic, null, tint = c.emerald) },
        title = { Text(t("Ghi bằng giọng nói")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("“$transcript”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = c.inkMuted)
                PillToggle(listOf(t("Thu"), t("Chi")), when (type) { TxType.INCOME -> 0; TxType.EXPENSE -> 1; null -> -1 },
                    { type = if (it == 0) TxType.INCOME else TxType.EXPENSE })
                if (type == null) Text(t("Chọn Thu hoặc Chi"), style = MaterialTheme.typography.bodySmall, color = c.expense)
                Text(
                    parsed.amount?.let { money(it) } ?: t("Chưa nghe rõ số tiền"),
                    style = MoneyStyle.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold), color = when { parsed.amount == null -> c.expense; type == TxType.INCOME -> c.income; else -> c.expense },
                )
                if (parsed.currency != null && parsed.currency != app.code) Text(
                    t("Bạn nói {0}, app đang dùng {1} — số tiền giữ nguyên, không quy đổi.", parsed.currency, app.code),
                    style = MaterialTheme.typography.bodySmall, color = c.goldDeep,
                )
                Text(note.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                Text(date(createdAt), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                if (wallets.size >= 2) WalletPicker(wallets, walletId, { walletId = it })
                debtLine(action, type ?: TxType.EXPENSE, debts)?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Handshake, null, tint = c.goldDeep, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = c.goldDeep)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onRetry) { Text(t("Nói lại")) }
                    TextButton(onClick = {
                        onEdit(VoicePrefill(type ?: TxType.EXPENSE, parsed.amount, note, createdAt, walletId))
                    }) { Text(t("Sửa")) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = type != null && parsed.amount != null,
                onClick = {
                    val ty = type ?: return@TextButton
                    val amount = parsed.amount ?: return@TextButton
                    scope.launch {
                        repo.saveWithDebt(
                            Transaction(periodId = repo.currentPeriod().id, type = ty, amount = amount, note = note, createdAt = createdAt, walletId = walletId),
                            action,
                        )
                        DataEvents.bump()
                        Toast.makeText(context, if (ty == TxType.INCOME) t("Đã thêm khoản thu: {0}", "${money(amount)} · $note")
                            else t("Đã thêm khoản chi: {0}", "${money(amount)} · $note"), Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                },
            ) { Text(t("Lưu")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Hủy")) } },
        shape = RoundedCornerShape(28.dp),
    )
}

/** Nút micro lớn trên Trang chủ. */
@Composable
fun VoiceButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Wimm.colors
    PremiumCard(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Mic, null, tint = c.emerald, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(t("Nói để ghi thu chi"), style = MaterialTheme.typography.titleSmall, color = c.ink)
                Text(t("VD: “Thu 5000 rub từ quỹ cá nhân”"), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
            }
        }
    }
}
