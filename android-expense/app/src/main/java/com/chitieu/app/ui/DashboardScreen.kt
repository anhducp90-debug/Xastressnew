package com.chitieu.app.ui

import com.chitieu.app.t
import com.chitieu.app.tk
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.profile
import com.chitieu.app.data.setProfile
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.LocalFireDepartment
import com.chitieu.app.data.Debt
import com.chitieu.app.data.DebtDirection
import com.chitieu.app.data.FinancialHealth
import com.chitieu.app.data.Pending
import com.chitieu.app.data.Repository
import com.chitieu.app.data.transfer
import com.chitieu.app.data.saveWallet
import com.chitieu.app.data.walletStats
import com.chitieu.app.data.Summary
import com.chitieu.app.data.Transaction
import com.chitieu.app.data.TxType
import kotlinx.coroutines.launch

/** Chỉ chào "mừng trở lại" một lần cho mỗi lần chạy app. */
private var welcomeChecked = false

private enum class Sort(private val key: String) {
    NEWEST(tk("Mới nhất")), OLDEST(tk("Cũ nhất")), LARGEST(tk("Số tiền lớn nhất"));

    val label: String get() = t(key)
}

@Composable
fun DashboardScreen(
    repo: Repository,
    refreshKey: Int,
    onRefresh: () -> Unit,
    onAdd: (TxType) -> Unit,
    onEdit: (Transaction) -> Unit,
    onHistory: () -> Unit,
    onReport: () -> Unit,
    onPending: (Pending) -> Unit,
    onImage: (String) -> Unit,
    onBudget: () -> Unit = {},
    onGoals: () -> Unit = {},
    onDebts: () -> Unit = {},
    onPet: () -> Unit = {},
    onMissions: () -> Unit = {},
    onEnableLife: () -> Unit = {},
    onVoiceEdit: (VoicePrefill) -> Unit = {},
    onWallet: (Long) -> Unit = {},
) {
    val c = Wimm.colors
    val context = LocalContext.current
    // Ghi bằng giọng nói: nghe → hộp xác nhận
    var voiceText by remember { mutableStateOf<String?>(null) }
    val listen = rememberVoiceInput { voiceText = it }
    voiceText?.let { text ->
        VoiceConfirmDialog(
            repo, text,
            onDismiss = { voiceText = null; onRefresh() },
            onRetry = { voiceText = null; listen() },
            onEdit = { voiceText = null; onVoiceEdit(it) },
        )
    }
    var summary by remember { mutableStateOf<Summary?>(null) }
    var txs by remember { mutableStateOf<List<Transaction>>(emptyList()) }
    var pendings by remember { mutableStateOf<List<Pending>>(emptyList()) }
    var debts by remember { mutableStateOf<List<Debt>>(emptyList()) }
    var walletStats by remember { mutableStateOf<List<com.chitieu.app.data.WalletStat>>(emptyList()) }
    var addWallet by remember { mutableStateOf(false) }
    var transferOpen by remember { mutableStateOf(false) }
    var health by remember { mutableStateOf<FinancialHealth.Score?>(null) }
    var life by remember { mutableStateOf<LifeSnapshot?>(null) }
    var inviteDismissed by remember { mutableStateOf(context.getSharedPreferences("settings", 0).getBoolean("life_invite_dismissed", false)) }
    val external by DataEvents.changes.collectAsState()
    var filter by rememberSaveable { mutableStateOf<TxType?>(null) }
    var sort by rememberSaveable { mutableStateOf(Sort.NEWEST) }
    var sortMenu by remember { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSettle by remember { mutableStateOf(false) }
    var settledResult by remember { mutableStateOf<Pair<Summary, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(refreshKey, external) {
        val p = repo.currentPeriod()
        summary = repo.summary(p)
        txs = repo.transactions(p.id)
        pendings = repo.pendings()
        debts = repo.debts()
        walletStats = repo.walletStats()
        health = FinancialHealth.load(repo)
        life = if (AppSettings.lifeEnabled) loadLife(repo, com.chitieu.app.life.Catalog.get(context)).takeIf { it.activated } else null
    }
    if (addWallet) WalletEditDialog(
        initial = null, onDismiss = { addWallet = false },
        onSave = { w, def -> scope.launch { repo.saveWallet(w, def); addWallet = false; walletStats = repo.walletStats() } },
    )
    if (transferOpen && walletStats.size >= 2) TransferDialog(
        walletStats, null, onDismiss = { transferOpen = false },
        onConfirm = { f, to, amt, note -> scope.launch { repo.transfer(f, to, amt, note); transferOpen = false; walletStats = repo.walletStats() } },
    )
    // Chào mừng trở lại sau ≥3 ngày (một lần mỗi lần mở app)
    LaunchedEffect(life?.activated) {
        if (life?.activated == true && !welcomeChecked) {
            welcomeChecked = true
            val last = repo.profile("last_seen")?.toLongOrNull()
            val now = System.currentTimeMillis()
            if (last != null && now - last >= 3 * 86_400_000L) Praise.show(t("Chào mừng trở lại! Mình tiếp tục theo nhịp của bạn nhé."), Mood.HAPPY)
            repo.setProfile("last_seen", now.toString())
        }
    }

    Box(Modifier.fillMaxSize().background(c.ivory)) {
        // Hoạ tiết nền rất nhẹ ở góc trên phải
        Canvas(Modifier.fillMaxWidth().height(320.dp)) {
            drawCircle(
                Brush.radialGradient(listOf(c.emerald.copy(alpha = 0.07f), Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 0.8f),
                radius = size.width * 0.8f, center = Offset(size.width, 0f),
            )
            val p = Path().apply {
                moveTo(size.width * 0.55f, 0f)
                quadraticTo(size.width * 0.75f, size.height * 0.35f, size.width, size.height * 0.28f)
            }
            drawPath(p, c.emerald.copy(alpha = 0.06f), style = Stroke(1.5.dp.toPx()))
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(Modifier.statusBarsPadding().padding(top = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WimmLogo(50.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("WIMM", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp), color = c.emeraldDeep.takeIf { c == LightWimm } ?: c.ink)
                            Text("Where Is My Money", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                        }
                        life?.let { l ->
                            Row(
                                Modifier.clip(CircleShape).clickable(onClick = onMissions).padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.LocalFireDepartment, t("Chuỗi ngày"), tint = c.gold, modifier = Modifier.size(18.dp))
                                Text("${l.streak}", style = MoneyStyle.copy(fontWeight = FontWeight.Bold), color = c.goldDeep)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.Diamond, "Gem", tint = c.gold, modifier = Modifier.size(16.dp))
                                Text("${l.wallet.gems}", style = MoneyStyle.copy(fontWeight = FontWeight.Bold), color = c.goldDeep)
                            }
                        }
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(Icons.Outlined.Search, t("Tìm kiếm"), tint = c.ink)
                        }
                        Box {
                            IconButton(onClick = {
                                if (pendings.isNotEmpty()) scope.launch { listState.animateScrollToItem(6) }
                                else Toast.makeText(context, t("Không có giao dịch mới từ thông báo"), Toast.LENGTH_SHORT).show()
                            }) { Icon(Icons.Outlined.Notifications, t("Thông báo"), tint = c.ink) }
                            if (pendings.isNotEmpty()) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).offset((-10).dp, 10.dp).size(9.dp)
                                        .clip(CircleShape).background(c.gold).border(1.5.dp, c.ivory, CircleShape)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(t("Quản lý chi tiêu"), style = MaterialTheme.typography.headlineLarge, color = c.ink)
                    Text(
                        t("Theo dõi dòng tiền  •  Kiểm soát chi tiêu"),
                        style = MaterialTheme.typography.bodyMedium, color = c.inkMuted,
                    )
                    if (searching) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            query, { query = it },
                            placeholder = { Text(t("Tìm theo nội dung giao dịch")) },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                life?.let { l -> PetStrip(l, (summary?.balance ?: 0) < 0, onPet) }
                    ?: if (com.chitieu.app.BuildConfig.LIFE && !AppSettings.lifeEnabled && !inviteDismissed) LifeInviteCard(
                        onEnable = onEnableLife,
                        onDismiss = {
                            inviteDismissed = true
                            context.getSharedPreferences("settings", 0).edit().putBoolean("life_invite_dismissed", true).apply()
                        },
                    ) else Unit
            }
            item { summary?.let { HeroCard(it, onHistory) } }
            item { if (walletStats.isNotEmpty()) WalletStrip(walletStats, onOpen = { onWallet(it.id) }, onAdd = { addWallet = true }, onTransfer = { transferOpen = true }) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton(
                        t("Thu"), Icons.Default.Add, Brush.linearGradient(listOf(c.forest, c.emeraldDeep)), Color.White,
                        Modifier.weight(1f), elevated = true,
                    ) { onAdd(TxType.INCOME) }
                    ActionButton(t("Chi"), Icons.Default.Remove, Brush.linearGradient(listOf(c.expenseSoft, c.expenseSoft)), c.expense, Modifier.weight(1f)) {
                        onAdd(TxType.EXPENSE)
                    }
                    ActionButton(t("Quyết toán"), Icons.Default.TaskAlt, Brush.linearGradient(listOf(c.goldSoft, c.goldSoft)), c.goldDeep, Modifier.weight(1.25f)) {
                        showSettle = true
                    }
                }
            }
            item {
                VoiceButton(onClick = listen)
            }
            item { HomeQuickLinks(onBudget, onGoals, onDebts) }
            item { life?.let { HomeMissions(it, onMissions) } }
            item {
                if (pendings.isNotEmpty()) PendingCard(
                    pendings,
                    onOpen = onPending,
                    onAccept = { p -> scope.launch { repo.acceptPending(p); onRefresh() } },
                    onDismiss = { p -> scope.launch { repo.resolvePending(p.id); onRefresh() } },
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(t("Tất cả"), filter == null) { filter = null }
                    Chip(t("Thu"), filter == TxType.INCOME) { filter = TxType.INCOME }
                    Chip(t("Chi"), filter == TxType.EXPENSE) { filter = TxType.EXPENSE }
                    Spacer(Modifier.weight(1f))
                    Box {
                        Box(
                            Modifier.size(44.dp).shadow(6.dp, RoundedCornerShape(14.dp), spotColor = c.shadow.copy(alpha = 0.12f))
                                .clip(RoundedCornerShape(14.dp)).background(c.card).clickable { sortMenu = true },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Tune, t("Sắp xếp"), tint = c.ink) }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            Sort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.label, fontWeight = if (s == sort) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = { sort = s; sortMenu = false },
                                )
                            }
                        }
                    }
                }
            }
            val filtered = txs
                .filter { filter == null || it.type == filter }
                .filter { query.isBlank() || it.note.contains(query.trim(), ignoreCase = true) }
                .let { l ->
                    when (sort) {
                        Sort.NEWEST -> l
                        Sort.OLDEST -> l.reversed()
                        Sort.LARGEST -> l.sortedByDescending { it.amount }
                    }
                }
            val shown = if (showAll || query.isNotBlank()) filtered else filtered.take(5)
            item {
                SectionHeader(
                    t("Giao dịch gần đây"),
                    action = if (filtered.size > 5 && query.isBlank()) (if (showAll) t("Thu gọn") else t("Xem tất cả")) else null,
                    onAction = { showAll = !showAll },
                )
            }
            item {
                if (shown.isEmpty()) {
                    PremiumCard(Modifier.fillMaxWidth(), padding = 24.dp) {
                        Text(
                            if (query.isNotBlank()) t("Không tìm thấy giao dịch phù hợp.")
                            else t("Chưa có giao dịch nào trong kỳ này.\nBấm \"Thu\" hoặc \"Chi\" để thêm."),
                            style = MaterialTheme.typography.bodyMedium, color = c.inkMuted,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                } else {
                    PremiumCard(Modifier.fillMaxWidth()) {
                        shown.forEachIndexed { i, tx ->
                            if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 76.dp))
                            TxRow(tx, onClick = { onEdit(tx) }, onImageClick = onImage,
                                wallet = if (walletStats.size >= 2) walletStats.firstOrNull { it.wallet.id == tx.walletId }?.wallet else null)
                        }
                    }
                }
            }
            item { summary?.let { SpendingCard(it, onReport) } }
            item { health?.let { HealthChip(it, onReport) } }
        }
    }

    if (showSettle && summary != null) {
        SettleDialog(
            summary = summary!!,
            debts = debts,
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
            title = { Text(t("Đã quyết toán")) },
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
    }
}

// ------------------------------------------------------------ Thẻ số dư

@Composable
private fun HeroCard(s: Summary, onHistory: () -> Unit) {
    val c = Wimm.colors
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .shadow(18.dp, shape, ambientColor = c.shadow.copy(alpha = 0.2f), spotColor = c.shadow.copy(alpha = 0.35f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(c.emeraldDeep, c.forest), start = Offset.Zero, end = Offset(900f, 700f)))
    ) {
        // Ánh sáng và đường cong mềm
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), center = Offset(size.width * 0.85f, size.height * 0.2f), radius = size.width * 0.55f),
                radius = size.width * 0.55f, center = Offset(size.width * 0.85f, size.height * 0.2f),
            )
            val p = Path().apply {
                moveTo(0f, size.height * 0.62f)
                cubicTo(size.width * 0.3f, size.height * 0.45f, size.width * 0.6f, size.height * 0.75f, size.width, size.height * 0.5f)
            }
            drawPath(p, Color.White.copy(alpha = 0.06f), style = Stroke(1.5.dp.toPx()))
        }
        WalletIllustration(Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 8.dp).size(width = 128.dp, height = 104.dp))
        Column(Modifier.padding(20.dp)) {
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onHistory).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.CalendarMonth, null, tint = c.onHero, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Kỳ hiện tại · từ {0}", date(s.period.startAt)), style = MaterialTheme.typography.labelLarge, color = c.onHero)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.KeyboardArrowDown, t("Lịch sử quyết toán"), tint = c.onHero, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(t("Số tiền còn lại"), style = MaterialTheme.typography.bodyMedium, color = c.onHeroMuted)
            val text = money(s.balance)
            Text(
                text,
                style = MoneyStyle.copy(
                    fontSize = when {
                        text.length > 15 -> 24.sp
                        text.length > 12 -> 28.sp
                        else -> 34.sp
                    },
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
                ),
                color = c.onHero, maxLines = 1, softWrap = false,
                modifier = Modifier.fillMaxWidth(0.64f),
            )
            if (s.balance < 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    t("Đang âm (nợ)"), style = MaterialTheme.typography.labelMedium, color = Color(0xFFB0443C),
                    modifier = Modifier.clip(CircleShape).background(Color(0xFFFBE3DF)).padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (s.period.carryIn != 0L) {
                Spacer(Modifier.height(6.dp))
                Text(
                    (if (s.period.carryIn < 0) t("Gồm nợ kỳ trước ") else t("Gồm dư kỳ trước ")) + signedMoney(s.period.carryIn),
                    style = MaterialTheme.typography.bodySmall, color = c.onHeroMuted,
                )
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeroTotal(t("Tổng thu"), s.income, Icons.Default.ArrowUpward, Color(0xFF2F9A6F), Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(40.dp).background(Color.White.copy(alpha = 0.16f)))
                Spacer(Modifier.width(16.dp))
                HeroTotal(t("Tổng chi"), s.expense, Icons.Default.ArrowDownward, Color(0xFFD9675F), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroTotal(label: String, amount: Long, icon: ImageVector, circle: Color, modifier: Modifier) {
    val c = Wimm.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(38.dp).shadow(4.dp, CircleShape).clip(CircleShape)
                .background(Brush.linearGradient(listOf(circle.copy(alpha = 0.85f), circle))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodySmall, color = c.onHeroMuted)
            Text(money(amount), style = MoneyStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = c.onHero, maxLines = 1)
        }
    }
}

// ------------------------------------------------------------ Nút & chip

@Composable
private fun ActionButton(
    label: String, icon: ImageVector, bg: Brush, fg: Color, modifier: Modifier,
    elevated: Boolean = false, onClick: () -> Unit,
) {
    val c = Wimm.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .height(56.dp)
            .then(if (elevated) Modifier.shadow(10.dp, shape, spotColor = c.shadow.copy(alpha = 0.3f)) else Modifier)
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        // Nhãn dài (VD "Expense", "Расчёт") dùng cỡ chữ nhỏ hơn để không bị cắt trên màn hình hẹp
        Text(label, style = if (label.length > 6) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, color = fg, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Wimm.colors
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.White else c.ink,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) c.emeraldDeep else c.card)
            .border(1.dp, if (selected) c.emeraldDeep else c.outline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

// ------------------------------------------------------------ Danh sách giao dịch

@Composable
fun TxRow(tx: Transaction, onClick: () -> Unit, onImageClick: (String) -> Unit, wallet: com.chitieu.app.data.Wallet? = null) {
    val c = Wimm.colors
    val income = tx.type == TxType.INCOME
    val cat = categoryOf(tx.type, tx.note)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(cat.icon, if (income) c.income else c.expense, if (income) c.emeraldSoft else c.expenseSoft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tx.note.ifBlank { cat.label }, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${time(tx.createdAt)} · ${date(tx.createdAt)}", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                if (wallet != null) { Spacer(Modifier.width(8.dp)); WalletTag(wallet) }
                tx.imagePath?.let { path ->
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.ReceiptLong, t("Xem ảnh hóa đơn"), tint = c.gold,
                        modifier = Modifier.size(16.dp).clickable { onImageClick(path) },
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            (if (income) "+" else "-") + money(tx.amount),
            style = MoneyStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            color = if (income) c.income else c.expense,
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
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth()) {
        Column(Modifier.background(c.goldSoft.copy(alpha = 0.5f)).padding(vertical = 10.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.NotificationsActive, null, tint = c.gold)
                Spacer(Modifier.width(8.dp))
                Text(t("Phát hiện từ thông báo ({0})", items.size), style = MaterialTheme.typography.titleSmall, color = c.ink)
            }
            Text(
                t("✓ thêm · ✕ bỏ qua · chạm để sửa trước khi thêm"),
                style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            items.forEach { p ->
                val income = p.type == TxType.INCOME
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (income) "+" else "-") + money(p.amount),
                            style = MoneyStyle.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            color = if (income) c.income else c.expense,
                        )
                        Text(p.note, style = MaterialTheme.typography.bodyMedium, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${p.appLabel} · ${dateTime(p.postedAt)}", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                    }
                    IconButton(onClick = { onAccept(p) }) { Icon(Icons.Default.Check, t("Thêm"), tint = c.income) }
                    IconButton(onClick = { onDismiss(p) }) { Icon(Icons.Default.Close, t("Bỏ qua"), tint = c.inkMuted) }
                }
            }
        }
    }
}

// ------------------------------------------------------------ Tình hình chi tiêu

@Composable
private fun SpendingCard(s: Summary, onReport: () -> Unit) {
    val c = Wimm.colors
    val base = s.income + maxOf(s.period.carryIn, 0)
    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.BarChart, null, tint = c.emerald)
            Spacer(Modifier.width(10.dp))
            Text(t("Tình hình chi tiêu kỳ này"), style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.weight(1f))
            Text(
                t("Chi tiết  ›"), style = MaterialTheme.typography.labelMedium, color = c.inkMuted,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onReport).padding(4.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        if (base <= 0) {
            Text(
                if (s.expense > 0) t("Đã chi {0} · chưa có khoản thu trong kỳ", money(s.expense)) else t("Chưa có thu chi trong kỳ này"),
                style = MaterialTheme.typography.bodyMedium, color = c.inkMuted,
            )
            return@PremiumCard
        }
        val ratio = s.expense.toFloat() / base
        val over = ratio > 1f
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(12.dp).clip(CircleShape).background(if (over) c.expenseSoft else c.outline)) {
                Box(
                    Modifier.fillMaxWidth(if (over) 1f / ratio else ratio).fillMaxHeight().clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(c.forest, c.emeraldDeep)))
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                "%.1f%%".format(ratio * 100).replace('.', ','),
                style = MoneyStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                color = if (over) c.expense else c.emerald,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            t("Đã chi {0} / Tổng thu {1}", money(s.expense), money(base)),
            style = MaterialTheme.typography.bodyMedium, color = c.inkMuted,
        )
    }
}

// ------------------------------------------------------------ Quyết toán

@Composable
private fun SettleDialog(summary: Summary, debts: List<Debt>, onDismiss: () -> Unit, onConfirm: (carry: Boolean) -> Unit) {
    val c = Wimm.colors
    val b = summary.balance
    val owedToMe = debts.filter { it.direction == DebtDirection.OWED_TO_ME && !it.settled }.sumOf { it.remaining }
    val iOwe = debts.filter { it.direction == DebtDirection.I_OWE && !it.settled }.sumOf { it.remaining }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Quyết toán kỳ này")) },
        text = {
            Column {
                Text(t("Từ {0} đến hôm nay", date(summary.period.startAt)), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                Spacer(Modifier.height(10.dp))
                if (summary.period.carryIn != 0L) {
                    SummaryLine(if (summary.period.carryIn < 0) t("Nợ kỳ trước") else t("Dư kỳ trước"), signedMoney(summary.period.carryIn))
                }
                SummaryLine(t("Tổng thu"), money(summary.income), c.income)
                SummaryLine(t("Tổng chi"), money(summary.expense), c.expense)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = c.outline)
                SummaryLine(if (b < 0) t("Còn lại (âm)") else t("Còn lại"), money(b), if (b < 0) c.expense else c.income, bold = true)
                if (owedToMe > 0 || iOwe > 0) {
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.goldSoft).padding(10.dp)) {
                        Text(t("Sổ nợ"), style = MaterialTheme.typography.labelLarge, color = c.goldDeep)
                        if (owedToMe > 0) Text(t("Người khác còn nợ bạn {0}", money(owedToMe)), style = MaterialTheme.typography.bodySmall, color = c.ink)
                        if (iOwe > 0) Text(t("Bạn còn nợ {0}", money(iOwe)), style = MaterialTheme.typography.bodySmall, color = c.ink)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    when {
                        b < 0 -> t("Bạn có muốn ghi nợ {0} sang kỳ sau không?", money(-b))
                        b > 0 -> t("Bạn có muốn chuyển số dư {0} sang kỳ sau không?", money(b))
                        else -> t("Số dư bằng 0. Kỳ sau sẽ bắt đầu từ {0}.", money(0))
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(16.dp))
                if (b != 0L) {
                    Button(
                        onClick = { onConfirm(true) }, modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                    ) { Text(if (b < 0) t("Có, ghi nợ sang kỳ sau") else t("Có, chuyển sang kỳ sau")) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onConfirm(false) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                        Text(t("Không, bắt đầu lại từ 0"))
                    }
                } else {
                    Button(
                        onClick = { onConfirm(false) }, modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                    ) { Text(t("Quyết toán")) }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onDismiss) { Text(t("Hủy"), color = c.inkMuted) }
                }
            }
        },
        confirmButton = {},
    )
}
