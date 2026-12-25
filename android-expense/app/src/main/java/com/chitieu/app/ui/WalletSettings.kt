package com.chitieu.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Wallet
import com.chitieu.app.data.WalletStat
import com.chitieu.app.data.appWallets
import com.chitieu.app.data.forgetAppWallet
import com.chitieu.app.data.rememberAppWallet
import com.chitieu.app.data.removeWallet
import com.chitieu.app.data.reorderWallets
import com.chitieu.app.data.saveWallet
import com.chitieu.app.data.walletStats
import com.chitieu.app.t
import kotlinx.coroutines.launch

/** Mục "Ví" trong Cài đặt: danh sách, thêm, sửa, sắp xếp, ví mặc định, ví đã lưu trữ, ví theo app ngân hàng. */
@Composable
fun WalletManager() {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val external by DataEvents.changes.collectAsState()
    var reload by remember { mutableIntStateOf(0) }
    var all by remember { mutableStateOf<List<WalletStat>>(emptyList()) }
    var apps by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var editing by remember { mutableStateOf<Wallet?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var appPick by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(external, reload) {
        all = repo.walletStats(includeArchived = true)
        apps = repo.appWallets()
    }
    val active = all.filter { !it.wallet.archived }
    val archived = all.filter { it.wallet.archived }
    fun changed() { reload++; DataEvents.bump() }
    fun move(i: Int, d: Int) {
        val ids = active.map { it.wallet.id }.toMutableList()
        val j = i + d
        if (j !in ids.indices) return
        ids[i] = ids[j].also { ids[j] = ids[i] }
        scope.launch { repo.reorderWallets(ids); changed() }
    }
    fun appLabel(pkg: String) = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(Modifier.fillMaxWidth()) {
            active.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 68.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { editing = s.wallet }.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WalletBadge(s.wallet)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.wallet.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(money(s.balance), style = MaterialTheme.typography.bodySmall, color = if (s.balance < 0) c.expense else c.inkMuted)
                            if (s.wallet.isDefault) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    t("Mặc định"), style = MaterialTheme.typography.labelSmall, color = c.emerald,
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).padding(horizontal = 2.dp),
                                )
                            }
                        }
                    }
                    if (active.size > 1) {
                        IconButton(onClick = { move(i, -1) }, enabled = i > 0, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.ArrowUpward, t("Lên trên"), modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { move(i, 1) }, enabled = i < active.lastIndex, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.ArrowDownward, t("Xuống dưới"), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            HorizontalDivider(color = c.outline)
            Row(
                Modifier.fillMaxWidth().clickable { adding = true }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Add, null, tint = c.emerald)
                Spacer(Modifier.width(12.dp))
                Text(t("Thêm ví"), color = c.emerald, style = MaterialTheme.typography.titleSmall)
            }
        }

        if (archived.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { showArchived = !showArchived }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("Ví đã lưu trữ ({0})", archived.size), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(if (showArchived) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (showArchived) archived.forEach { s ->
                HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    WalletBadge(s.wallet, 34)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.wallet.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(money(s.balance), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                    }
                    TextButton(onClick = { scope.launch { repo.saveWallet(s.wallet.copy(archived = false), makeDefault = false); changed() } }) {
                        Text(t("Khôi phục"))
                    }
                }
            }
        }

        if (apps.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
            Text(
                t("Thông báo ngân hàng vào ví"), style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 14.dp, top = 14.dp, end = 14.dp),
            )
            apps.forEach { (pkg, wid) ->
                val w = all.firstOrNull { it.wallet.id == wid }?.wallet
                Row(
                    Modifier.fillMaxWidth().clickable { appPick = pkg }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Notifications, null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(appLabel(pkg), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (w != null) WalletTag(w)
                }
            }
        }
    }

    editing?.let { w ->
        WalletEditDialog(
            initial = w, onDismiss = { editing = null },
            onSave = { nw, def -> scope.launch { repo.saveWallet(nw, def); editing = null; changed() } },
            onRemove = { scope.launch { repo.removeWallet(w.id); editing = null; changed() } },
        )
    }
    if (adding) WalletEditDialog(
        initial = null, onDismiss = { adding = false },
        onSave = { nw, def -> scope.launch { repo.saveWallet(nw, def); adding = false; changed() } },
    )
    appPick?.let { pkg ->
        var sel by remember(pkg) { mutableStateOf(apps.firstOrNull { it.first == pkg }?.second ?: 0L) }
        AlertDialog(
            onDismissRequest = { appPick = null },
            title = { Text(appLabel(pkg)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("Giao dịch từ thông báo của app này sẽ vào ví:"), style = MaterialTheme.typography.bodyMedium)
                    WalletPicker(active.map { it.wallet }, sel, { sel = it })
                    Box(Modifier.fillMaxWidth()) {
                        TextButton(onClick = { scope.launch { repo.forgetAppWallet(pkg); appPick = null; changed() } }) {
                            Text(t("Dùng ví mặc định"), color = c.expense)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { scope.launch { repo.rememberAppWallet(pkg, sel); appPick = null; changed() } }) { Text(t("Lưu")) } },
            dismissButton = { TextButton(onClick = { appPick = null }) { Text(t("Hủy")) } },
        )
    }
}
