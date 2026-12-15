package com.chitieu.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.LedgerEntry
import com.chitieu.app.data.Life
import com.chitieu.app.data.LevelInfo
import com.chitieu.app.data.MissionState
import com.chitieu.app.data.MissionStatus
import com.chitieu.app.data.Repository
import com.chitieu.app.data.ShopItem
import com.chitieu.app.data.Wallet
import com.chitieu.app.data.activeDays
import com.chitieu.app.data.buy
import com.chitieu.app.data.claim
import com.chitieu.app.data.grant
import com.chitieu.app.data.grantStreakMilestones
import com.chitieu.app.data.ledger
import com.chitieu.app.data.missionFacts
import com.chitieu.app.data.ownedItems
import com.chitieu.app.data.profile
import com.chitieu.app.data.setProfile
import com.chitieu.app.data.wallet
import com.chitieu.app.data.zone
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

// ================================================================ Trạng thái chung

data class LifeSnapshot(
    val activated: Boolean,
    val petName: String,
    val room: String,
    val wallet: Wallet,
    val level: LevelInfo,
    val daily: List<MissionState>,
    val weekly: List<MissionState>,
    val streak: Int,
    val activeDays: Set<LocalDate>,
    val owned: Set<String>,
) {
    val claimable: Int get() = (daily + weekly).count { it.status == MissionStatus.COMPLETED }
}

suspend fun loadLife(repo: Repository): LifeSnapshot {
    val today = LocalDate.now(zone())
    val f = repo.missionFacts(today)
    val active = f.activeDays()
    val streak = Life.streak(active, today)
    val activated = repo.profile("activated") == "1"
    if (activated) {
        repo.grantStreakMilestones(streak).forEach { days ->
            Praise.show(
                if (days == 7) "Bảy ngày bền bỉ. Wimmi tự hào về bạn!"
                else "Chuỗi $days ngày · ${Life.STREAK_NAMES[days]}! +${Life.STREAK_MILESTONES.first { it.first == days }.second} Gem",
                Mood.PROUD,
            )
        }
    }
    val w = repo.wallet()
    return LifeSnapshot(
        activated = activated,
        petName = repo.profile("pet_name") ?: "Wimmi",
        room = repo.profile("room") ?: "room_ivory",
        wallet = w,
        level = Life.levelInfo(w.xp),
        daily = Life.evaluateDaily(f),
        weekly = Life.evaluateWeekly(f),
        streak = streak,
        activeDays = active,
        owned = repo.ownedItems(),
    )
}

// ================================================================ Lời khen theo ngữ cảnh

data class PraiseMsg(val text: String, val mood: Mood)

/** Lời khen chỉ phát ra sau một hành động đã được xác thực (spec §9.1). */
object Praise {
    val flow = MutableSharedFlow<PraiseMsg>(extraBufferCapacity = 8)
    fun show(text: String, mood: Mood = Mood.HAPPY) {
        if (AppSettings.lifeEnabled) flow.tryEmit(PraiseMsg(text, mood))
    }
}

@Composable
fun PraiseHost(modifier: Modifier = Modifier) {
    val c = Wimm.colors
    var current by remember { mutableStateOf<PraiseMsg?>(null) }
    LaunchedEffect(Unit) {
        Praise.flow.collect { m ->
            current = m
            delay(3200)
            current = null
            delay(300)
        }
    }
    AnimatedVisibility(
        visible = current != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        val m = current ?: return@AnimatedVisibility
        Row(
            Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(c.card)
                .border(1.dp, c.gold.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WimmiImage(m.mood, 44.dp)
            Spacer(Modifier.width(10.dp))
            Text(m.text, style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
    }
}

// ================================================================ Giới thiệu lần đầu (spec §4.1)

@Composable
fun LifeOnboarding(repo: Repository, onDone: () -> Unit, onLater: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("Wimmi") }
    Box(Modifier.fillMaxSize().background(c.ivory).systemBarsPadding().imePadding()) {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(220.dp).clip(RoundedCornerShape(40.dp))) {
                RoomBackground("room_ivory", Modifier.fillMaxSize())
                WimmiImage(if (step == 0) Mood.CURIOUS else if (step == 3) Mood.EXCITED else Mood.HAPPY, 220.dp)
            }
            Spacer(Modifier.height(24.dp))
            val (title, body) = when (step) {
                0 -> "Chào mừng đến WIMM LIFE" to "Mỗi thói quen tài chính tốt của bạn giúp thế giới nhỏ của Wimmi lớn lên. " +
                    "Không có hình phạt, không bắt buộc đăng nhập mỗi ngày, không cần trả tiền."
                1 -> "Đây là Wimmi" to "Người bạn đồng hành của bạn. Wimmi vui khi bạn ghi chép, xem tổng kết, giữ ngân sách và tiết kiệm."
                2 -> "Đặt tên cho bạn đồng hành" to ""
                else -> "Ngôi nhà đầu tiên" to "Wimmi đã có một căn phòng nhỏ. Nhiệm vụ đầu tiên: ghi một giao dịch hoặc xem Tổng kết. " +
                    "Hoàn thành nhiệm vụ để nhận XP và lên cấp; Gem dùng để trang trí phòng. XP và Gem không phải tiền thật."
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            if (step == 2) {
                OutlinedTextField(name, { name = it.take(20) }, singleLine = true, label = { Text("Tên") }, shape = RoundedCornerShape(16.dp))
            } else {
                Text(body, style = MaterialTheme.typography.bodyLarge, color = c.inkMuted, textAlign = TextAlign.Center)
            }
            if (step == 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "WIMM LIFE chỉ dùng việc bạn đã ghi giao dịch, xem tổng kết/ngân sách và góp vào mục tiêu — không dùng số tiền. Có thể tắt bất cứ lúc nào trong Cài đặt.",
                    style = MaterialTheme.typography.bodySmall, color = c.inkMuted, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = {
                    if (step < 3) step++ else scope.launch {
                        repo.setProfile("pet_name", name.trim().ifBlank { "Wimmi" })
                        repo.setProfile("room", "room_ivory")
                        repo.setProfile("activated", "1")
                        repo.grant("onboarding", Life.ONBOARDING_XP, 0, "Chào mừng đến WIMM LIFE")
                        Praise.show("Chào bạn! Mình là ${name.trim().ifBlank { "Wimmi" }}. +${Life.ONBOARDING_XP} XP đầu tiên!", Mood.EXCITED)
                        DataEvents.bump()
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
            ) { Text(if (step < 3) "Tiếp tục" else "Bắt đầu") }
            if (step == 0) TextButton(onClick = onLater) { Text("Để sau", color = c.inkMuted) }
        }
    }
}

// ================================================================ Tab Wimmi

@Composable
fun WimmiScreen(repo: Repository, refreshKey: Int, onHistory: () -> Unit, onDisabled: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val external by DataEvents.changes.collectAsState()
    var life by remember { mutableStateOf<LifeSnapshot?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var mood by remember { mutableStateOf(Mood.RELAXED) }
    val bounce = remember { Animatable(1f) }
    var rename by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refreshKey, external, reload) { life = loadLife(repo) }
    val l = life ?: return
    if (!l.activated) {
        LifeOnboarding(repo, onDone = { reload++ }, onLater = { AppSettings.updateLifeEnabled(false); onDisabled() })
        return
    }

    LazyColumn(
        Modifier.fillMaxSize().background(c.ivory),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Wimmi Home", style = MaterialTheme.typography.headlineMedium, color = c.ink)
                    Text("Your money. Your habits. Your little world.", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                }
                GemBadge(l.wallet.gems)
            }
        }
        item {
            PremiumCard(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(250.dp)) {
                    RoomBackground(l.room, Modifier.fillMaxSize())
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).scale(bounce.value)
                            .clip(CircleShape)
                            .clickable {
                                mood = listOf(Mood.HAPPY, Mood.EXCITED, Mood.CURIOUS, Mood.PROUD, Mood.RELAXED)
                                    .filter { it != mood }.random()
                                scope.launch { bounce.bounce() }
                            },
                    ) { WimmiImage(mood, 200.dp) }
                    Text(
                        mood.label, style = MaterialTheme.typography.labelMedium, color = c.goldDeep,
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(CircleShape).background(c.card.copy(alpha = 0.85f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l.petName, style = MaterialTheme.typography.titleLarge, color = c.ink)
                        IconButton(onClick = { rename = true }) { Icon(Icons.Default.Edit, "Đổi tên", tint = c.inkMuted, modifier = Modifier.size(18.dp)) }
                        Spacer(Modifier.weight(1f))
                        Text("Cấp ${l.level.level} · ${l.level.stage}", style = MaterialTheme.typography.labelLarge, color = c.emerald)
                    }
                    XpBar(l.level)
                    Text("Chạm vào ${l.petName} để chơi cùng nhé", style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item { StreakCard(l) }
        item { SectionHeader("WIMM Store", "Lịch sử phần thưởng", onHistory) }
        item {
            Text("Dùng Gem để trang trí phòng. Gem không có giá trị tiền thật.", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(Life.SHOP, key = { it.id }) { item ->
                    ShopCard(item, owned = item.id in l.owned, selected = item.id == l.room) {
                        scope.launch {
                            if (item.id in l.owned) {
                                repo.setProfile("room", item.id)
                            } else {
                                val err = repo.buy(item)
                                if (err == null) {
                                    repo.setProfile("room", item.id)
                                    Praise.show("Phòng mới thật đẹp! Cảm ơn bạn.", Mood.EXCITED)
                                } else message = err
                            }
                            reload++
                        }
                    }
                }
            }
        }
    }
    if (rename) {
        var name by remember { mutableStateOf(l.petName) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Text("Đổi tên bạn đồng hành") },
            text = { OutlinedTextField(name, { name = it.take(20) }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    rename = false
                    scope.launch { repo.setProfile("pet_name", name.trim().ifBlank { "Wimmi" }); reload++ }
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { rename = false }) { Text("Hủy") } },
        )
    }
    message?.let { m ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
    }
}

@Composable
fun GemBadge(gems: Int) {
    val c = Wimm.colors
    Row(
        Modifier.clip(CircleShape).background(c.goldSoft).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Diamond, "Gem", tint = c.gold, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("$gems", style = MoneyStyle.copy(fontWeight = FontWeight.Bold), color = c.goldDeep)
    }
}

@Composable
fun XpBar(level: LevelInfo) {
    val c = Wimm.colors
    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(c.outline)) {
        Box(
            Modifier.fillMaxWidth(level.xpIntoLevel.toFloat() / level.xpForNext).fillMaxHeight().clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(c.gold, Color(0xFFDDB45A))))
        )
    }
    Text(
        "${level.xpIntoLevel} / ${level.xpForNext} XP tới cấp ${level.level + 1}",
        style = MaterialTheme.typography.labelSmall, color = c.inkMuted, modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun StreakCard(l: LifeSnapshot) {
    val c = Wimm.colors
    val today = LocalDate.now(zone())
    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.LocalFireDepartment, null, tint = c.gold)
            Spacer(Modifier.width(8.dp))
            Text("Chuỗi ${l.streak} ngày", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.weight(1f))
            Life.STREAK_MILESTONES.firstOrNull { it.first > l.streak }?.let { (next, _) ->
                Text("Mốc tiếp: $next ngày", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (13 downTo 0).forEach { i ->
                val d = today.minusDays(i.toLong())
                val on = d in l.activeDays
                Box(
                    Modifier.size(18.dp).clip(CircleShape)
                        .background(if (on) c.emerald else c.outline)
                        .then(if (i == 0) Modifier.border(1.5.dp, c.gold, CircleShape) else Modifier),
                )
            }
        }
        Text(
            "14 ngày gần nhất · mỗi tuần được nghỉ 1 ngày mà không mất chuỗi",
            style = MaterialTheme.typography.labelSmall, color = c.inkMuted, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun ShopCard(item: ShopItem, owned: Boolean, selected: Boolean, onClick: () -> Unit) {
    val c = Wimm.colors
    PremiumCard(Modifier.width(140.dp), onClick = onClick) {
        Box(Modifier.fillMaxWidth().height(96.dp)) {
            RoomBackground(item.id, Modifier.fillMaxSize())
            if (selected) Icon(Icons.Default.CheckCircle, "Đang dùng", tint = c.emerald, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Column(Modifier.padding(10.dp)) {
            Text(item.name, style = MaterialTheme.typography.labelLarge, color = c.ink)
            Text(
                when {
                    selected -> "Đang dùng"
                    owned -> "Đã có · chạm để dùng"
                    else -> "${item.price} Gem"
                },
                style = MaterialTheme.typography.labelSmall, color = if (owned) c.inkMuted else c.goldDeep,
            )
        }
    }
}

// ================================================================ Tab Nhiệm vụ

@Composable
fun MissionsScreen(repo: Repository, refreshKey: Int, onDisabled: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val external by DataEvents.changes.collectAsState()
    var life by remember { mutableStateOf<LifeSnapshot?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var levelUp by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(refreshKey, external, reload) { life = loadLife(repo) }
    val l = life ?: return
    if (!l.activated) {
        LifeOnboarding(repo, onDone = { reload++ }, onLater = { AppSettings.updateLifeEnabled(false); onDisabled() })
        return
    }
    val onClaim: (MissionState) -> Unit = { m ->
        scope.launch {
            val r = repo.claim(m.def.code)
            if (r.granted) {
                Praise.show("+${m.def.xp} XP" + (if (m.def.gems > 0) " · +${m.def.gems} Gem" else "") + " — ${m.def.title}!", Mood.PROUD)
                if (r.levelAfter > r.levelBefore) levelUp = r.levelAfter
            }
            reload++
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().background(c.ivory),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Daily Adventures", style = MaterialTheme.typography.headlineMedium, color = c.ink)
                    Text("Nhiệm vụ từ thói quen tài chính thật", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                }
                GemBadge(l.wallet.gems)
            }
        }
        item {
            PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WimmiAvatar(Mood.HAPPY, 52.dp, l.room)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${l.petName} · Cấp ${l.level.level}", style = MaterialTheme.typography.titleSmall, color = c.ink)
                        XpBar(l.level)
                    }
                }
            }
        }
        item { Text("Hôm nay", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.padding(top = 8.dp)) }
        items(l.daily, key = { it.key }) { MissionCard(it, onClaim) }
        item { Text("Tuần này", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.padding(top = 8.dp)) }
        items(l.weekly, key = { it.key }) { MissionCard(it, onClaim) }
        item {
            Text(
                "Nhiệm vụ được xác nhận bằng dữ liệu thật: giao dịch bạn tự tạo (giao dịch đã xoá không tính), " +
                    "việc xem Tổng kết/Ngân sách và các lần góp vào mục tiêu. WIMM LIFE không dùng số tiền, " +
                    "không thưởng cho việc chi nhiều hay vay nợ. XP và Gem không phải tiền thật.",
                style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    levelUp?.let { lv -> LevelUpDialog(lv, l.petName) { levelUp = null } }
}

@Composable
fun MissionCard(m: MissionState, onClaim: (MissionState) -> Unit) {
    val c = Wimm.colors
    val locked = m.status == MissionStatus.LOCKED
    PremiumCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                when (m.status) {
                    MissionStatus.LOCKED -> Icons.Default.Lock
                    MissionStatus.CLAIMED -> Icons.Default.CheckCircle
                    else -> Icons.Default.Star
                },
                if (locked) c.inkMuted else if (m.status == MissionStatus.CLAIMED) c.emerald else c.gold,
                if (locked) c.outline else if (m.status == MissionStatus.CLAIMED) c.emeraldSoft else c.goldSoft,
                40.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.def.title, style = MaterialTheme.typography.titleSmall, color = if (locked) c.inkMuted else c.ink)
                Text(m.lockedReason ?: m.def.description, style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                if (!locked && m.status != MissionStatus.CLAIMED) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(c.outline)) {
                            Box(Modifier.fillMaxWidth(m.progress).fillMaxHeight().clip(CircleShape).background(c.emerald))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(m.progressText, style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            when (m.status) {
                MissionStatus.COMPLETED -> Button(
                    onClick = { onClaim(m) },
                    colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) { Text("Nhận") }
                MissionStatus.CLAIMED -> Text("Đã nhận", style = MaterialTheme.typography.labelMedium, color = c.emerald)
                else -> Column(horizontalAlignment = Alignment.End) {
                    Text("+${m.def.xp} XP", style = MaterialTheme.typography.labelMedium, color = c.goldDeep)
                    if (m.def.gems > 0) Text("+${m.def.gems} Gem", style = MaterialTheme.typography.labelSmall, color = c.goldDeep)
                }
            }
        }
    }
}

@Composable
fun LevelUpDialog(level: Int, petName: String, onDismiss: () -> Unit) {
    val c = Wimm.colors
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tuyệt!") } },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.scale(scale.value)) { WimmiImage(Mood.EXCITED, 140.dp) }
                Text("Lên cấp $level!", style = MaterialTheme.typography.headlineSmall, color = c.ink)
                Text("$petName đang lớn lên cùng thói quen của bạn · ${Life.stageOf(level)}", style = MaterialTheme.typography.bodyMedium, color = c.inkMuted, textAlign = TextAlign.Center)
            }
        },
    )
}

// ================================================================ Lịch sử phần thưởng

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardHistoryScreen(repo: Repository, onBack: () -> Unit) {
    val c = Wimm.colors
    var items by remember { mutableStateOf<List<LedgerEntry>?>(null) }
    LaunchedEffect(Unit) { items = repo.ledger() }
    Scaffold(
        containerColor = c.ivory,
        topBar = {
            TopAppBar(
                title = { Text("Lịch sử phần thưởng") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ivory),
            )
        },
    ) { padding ->
        val list = items ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp)) {
            if (list.isEmpty()) item { Muted("Chưa có phần thưởng nào.") }
            item {
                if (list.isNotEmpty()) PremiumCard(Modifier.fillMaxWidth()) {
                    list.forEachIndexed { i, e ->
                        if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 16.dp))
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ReceiptLong, null, tint = c.gold, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.reason, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                                Text(dateTime(e.at), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (e.xp != 0) Text("+${e.xp} XP", style = MaterialTheme.typography.labelLarge, color = c.emerald)
                                if (e.gems != 0) Text((if (e.gems > 0) "+" else "") + "${e.gems} Gem", style = MaterialTheme.typography.labelLarge, color = c.goldDeep)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ================================================================ Trên Trang chủ

/** Thẻ Wimmi gọn trên Trang chủ: không che thông tin tài chính. */
@Composable
fun PetStrip(l: LifeSnapshot, balanceNegative: Boolean, onOpen: () -> Unit) {
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth(), padding = 14.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WimmiAvatar(if (balanceNegative) Mood.SUPPORTIVE else Mood.HAPPY, 56.dp, l.room)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.petName, style = MaterialTheme.typography.titleSmall, color = c.ink)
                    Text("  ·  Cấp ${l.level.level}", style = MaterialTheme.typography.labelMedium, color = c.emerald)
                }
                XpBar(l.level)
                Text(
                    if (balanceNegative) "Không sao cả. Mình cùng đi từng bước một."
                    else if (l.claimable > 0) "Bạn có ${l.claimable} phần thưởng đang chờ nhận!"
                    else "Mỗi thói quen tốt là một bước tiến.",
                    style = MaterialTheme.typography.bodySmall, color = c.goldDeep,
                )
            }
        }
    }
}

@Composable
fun HomeMissions(l: LifeSnapshot, onOpen: () -> Unit) {
    val c = Wimm.colors
    val shown = l.daily.filter { it.status != MissionStatus.LOCKED }.take(3)
    PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nhiệm vụ hôm nay", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocalFireDepartment, null, tint = c.gold, modifier = Modifier.size(18.dp))
                Text(" ${l.streak} ngày", style = MaterialTheme.typography.labelLarge, color = c.goldDeep)
            }
        }
        shown.forEach { m ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val done = m.status == MissionStatus.COMPLETED || m.status == MissionStatus.CLAIMED
                Icon(if (done) Icons.Default.CheckCircle else Icons.Default.Star, null, tint = if (done) c.emerald else c.outline, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(m.def.title, style = MaterialTheme.typography.bodyMedium, color = c.ink, modifier = Modifier.weight(1f))
                Text("+${m.def.xp} XP", style = MaterialTheme.typography.labelMedium, color = c.goldDeep)
            }
        }
        Text(
            "Xem tất cả nhiệm vụ  ›", style = MaterialTheme.typography.labelLarge, color = c.emerald,
            modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen).padding(4.dp),
        )
    }
}

@Composable
fun LifeInviteCard(onEnable: () -> Unit, onDismiss: () -> Unit) {
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WimmiImage(Mood.CURIOUS, 64.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Khám phá WIMM LIFE", style = MaterialTheme.typography.titleSmall, color = c.ink)
                Text("Nuôi dưỡng Wimmi bằng thói quen tài chính tốt. Miễn phí, không áp lực.", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("Không, cảm ơn", color = c.inkMuted) }
            Button(onClick = onEnable, colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep)) { Text("Bật") }
        }
    }
}

@Composable
fun HomeQuickLinks(onBudget: () -> Unit, onGoals: () -> Unit, onDebts: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QuickLink("Ngân sách", Icons.Default.PieChart, Modifier.weight(1f), onBudget)
        QuickLink("Mục tiêu", Icons.Default.Flag, Modifier.weight(1f), onGoals)
        QuickLink("Sổ nợ", Icons.Default.Handshake, Modifier.weight(1f), onDebts)
    }
}

@Composable
private fun QuickLink(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = Wimm.colors
    PremiumCard(modifier, shape = RoundedCornerShape(18.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = c.emerald, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = c.ink, fontSize = 13.sp)
        }
    }
}
