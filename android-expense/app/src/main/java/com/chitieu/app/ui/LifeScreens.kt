package com.chitieu.app.ui

import com.chitieu.app.t
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WavingHand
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AchievementState
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.ClaimResult
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.LedgerEntry
import com.chitieu.app.data.LevelInfo
import com.chitieu.app.data.Life
import com.chitieu.app.data.MissionState
import com.chitieu.app.data.MissionStatus
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Wallet
import com.chitieu.app.data.achievements
import com.chitieu.app.data.buyItem
import com.chitieu.app.data.buyRoom
import com.chitieu.app.data.claim
import com.chitieu.app.data.ensureDefaultEquipment
import com.chitieu.app.data.equip
import com.chitieu.app.data.equipment
import com.chitieu.app.data.grant
import com.chitieu.app.data.grantAutomatic
import com.chitieu.app.data.ledger
import com.chitieu.app.data.missionFacts
import com.chitieu.app.data.ownedCatalogItems
import com.chitieu.app.data.ownedRooms
import com.chitieu.app.data.petXp
import com.chitieu.app.data.profile
import com.chitieu.app.data.roomItems
import com.chitieu.app.data.selectPet
import com.chitieu.app.data.setPlaced
import com.chitieu.app.data.setProfile
import com.chitieu.app.data.unequip
import com.chitieu.app.data.wallet
import com.chitieu.app.data.zone
import com.chitieu.app.life.AssetCache
import com.chitieu.app.life.Bounds
import com.chitieu.app.life.Catalog
import com.chitieu.app.life.CharacterDef
import com.chitieu.app.life.ItemDef
import com.chitieu.app.life.ItemMeshes
import com.chitieu.app.life.Model
import com.chitieu.app.life.Pet3D
import com.chitieu.app.life.PetController
import com.chitieu.app.life.PetPose
import com.chitieu.app.life.PetRenderer
import com.chitieu.app.life.SceneObject
import com.chitieu.app.life.StageDef
import com.chitieu.app.life.Vi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

// ================================================================ Trạng thái chung

data class LifeSnapshot(
    val activated: Boolean,
    val pet: CharacterDef,
    val petName: String,
    val petLevel: LevelInfo,
    val stage: StageDef,
    val player: LevelInfo,
    val wallet: Wallet,
    val missions: List<MissionState>,
    val streak: Int,
    val activeDays: Set<LocalDate>,
    val achievements: List<AchievementState>,
    val unlocked: Set<String>,
    val equipped: List<String>,
    val ownedItems: Set<String>,
    val room: String,
    val ownedRooms: Set<String>,
    val furniture: List<String>,
) {
    val claimable: Int get() = missions.count { it.status == MissionStatus.COMPLETED }
    val daily get() = missions.filter { it.def.cadence == "daily" }
}

suspend fun loadLife(repo: Repository, cat: Catalog): LifeSnapshot {
    val today = LocalDate.now(zone())
    var f = repo.missionFacts(today)
    val active = f.activeDays()
    val streak = Life.streak(active, today)
    val activated = repo.profile("activated") == "1"
    if (activated) {
        val got = repo.grantAutomatic(f, streak, cat)
        got.forEach { Praise.show(if (it == "Chuỗi 7 ngày") "Bảy ngày bền bỉ. Bạn đồng hành tự hào về bạn!" else "$it — tuyệt vời!", Mood.PROUD) }
        if (got.isNotEmpty()) f = repo.missionFacts(today)
    }
    val pet = cat.character(repo.profile("active_pet") ?: cat.defaultCharacterId)
    repo.ensureDefaultEquipment(pet, cat)
    LifeUi.activePet = pet
    val w = repo.wallet()
    val player = Life.levelInfo(w.xp, cat)
    val petLevel = Life.levelInfo(repo.petXp(pet, cat), cat)
    val ach = repo.achievements()
    val achCount = ach.count { it.earnedAt != null }
    return LifeSnapshot(
        activated = activated,
        pet = pet,
        petName = repo.profile("nick:${pet.id}") ?: (if (pet.isDefault) repo.profile("pet_name") else null) ?: pet.name.get(),
        petLevel = petLevel,
        stage = pet.stageFor(petLevel.level),
        player = player,
        wallet = w,
        missions = Life.evaluate(f, cat),
        streak = streak,
        activeDays = active,
        achievements = ach,
        unlocked = cat.characters.filter { Life.unlocked(it, player.level, f.claimedKeys, achCount) }.map { it.id }.toSet(),
        equipped = repo.equipment(pet.id).values.toList(),
        ownedItems = repo.ownedCatalogItems(cat),
        room = repo.profile("room") ?: "room_ivory",
        ownedRooms = repo.ownedRooms(),
        furniture = repo.roomItems().toList(),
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
        Praise.flow.collect { m -> current = m; delay(3200); current = null; delay(300) }
    }
    AnimatedVisibility(
        visible = current != null,
        enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        val m = current ?: return@AnimatedVisibility
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                .clip(RoundedCornerShape(22.dp)).background(c.card).border(1.dp, c.gold.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActivePetPortrait(44.dp)
            Spacer(Modifier.width(10.dp))
            Text(m.text, style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
    }
}

// ================================================================ Giới thiệu lần đầu (spec §4.1)

@Composable
fun LifeOnboarding(repo: Repository, onDone: () -> Unit, onLater: () -> Unit) {
    val c = Wimm.colors
    val ctx = LocalContext.current
    val cat = remember { Catalog.get(ctx) }
    val wimmi = cat.character(cat.defaultCharacterId)
    val scope = rememberCoroutineScope()
    val ctl = remember { PetController() }
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(wimmi.name.get()) }
    LaunchedEffect(step) { ctl.play(if (step == 3) "cheer" else "wave") }
    Box(Modifier.fillMaxSize().background(c.ivory).systemBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(240.dp).clip(RoundedCornerShape(40.dp))) {
                RoomBackground("room_ivory", Modifier.fillMaxSize())
                Pet3D(wimmi, "baby", wimmi.defaultEquipment, cat, Modifier.fillMaxSize(), ctl, interactive = false)
            }
            Spacer(Modifier.height(24.dp))
            val (title, body) = when (step) {
                0 -> "Chào mừng đến WIMM LIFE" to "Mỗi thói quen tài chính tốt giúp thế giới nhỏ của bạn lớn lên. Không có hình phạt, không bắt buộc đăng nhập mỗi ngày, không cần trả tiền."
                1 -> "Đây là ${wimmi.name.get()}" to Vi.description(wimmi)
                2 -> "Đặt tên cho bạn đồng hành" to ""
                else -> "Ngôi nhà đầu tiên" to "Nhiệm vụ đầu tiên: ghi một giao dịch hoặc xem Tổng kết. Nhận XP để lên cấp và tiến hoá; Gem dùng để mua trang phục, nội thất. XP và Gem không phải tiền thật."
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            if (step == 2) OutlinedTextField(name, { name = it.take(20) }, singleLine = true, label = { Text("Tên") }, shape = RoundedCornerShape(16.dp))
            else Text(body, style = MaterialTheme.typography.bodyLarge, color = c.inkMuted, textAlign = TextAlign.Center)
            if (step == 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "WIMM LIFE chỉ dùng việc bạn đã ghi giao dịch, xem tổng kết/ngân sách, góp vào mục tiêu và quyết toán — không dùng số tiền. Có thể tắt bất cứ lúc nào trong Cài đặt.",
                    style = MaterialTheme.typography.bodySmall, color = c.inkMuted, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = {
                    if (step < 3) step++ else scope.launch {
                        val n = name.trim().ifBlank { wimmi.name.get() }
                        repo.setProfile("nick:${wimmi.id}", n)
                        repo.setProfile("active_pet", wimmi.id)
                        repo.setProfile("activated", "1")
                        repo.grant("onboarding", Life.ONBOARDING_XP, 0, "Chào mừng đến WIMM LIFE", petId = wimmi.id)
                        Praise.show("Chào bạn! Mình là $n. +${Life.ONBOARDING_XP} XP đầu tiên!", Mood.EXCITED)
                        DataEvents.bump()
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
            ) { Text(if (step < 3) "Tiếp tục" else "Bắt đầu") }
            if (step == 0) TextButton(onClick = onLater) { Text("Để sau", color = c.inkMuted) }
        }
    }
}

// ================================================================ Tab Wimmi: Nhà · Bộ sưu tập · Tiến hoá · Túi đồ

@Composable
fun WimmiScreen(repo: Repository, refreshKey: Int, onHistory: () -> Unit, onDisabled: () -> Unit) {
    val c = Wimm.colors
    val ctx = LocalContext.current
    val cat = remember { Catalog.get(ctx) }
    val external by DataEvents.changes.collectAsState()
    var life by remember { mutableStateOf<LifeSnapshot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(refreshKey, external, reload) {
        runCatching { loadLife(repo, cat) }.onSuccess { life = it; error = null }.onFailure { error = it.message ?: "Lỗi không xác định" }
    }
    error?.let { e -> ErrorState("Không tải được WIMM LIFE", e) { reload++ }; return }
    val l = life ?: run { LoadingState(); return }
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
        item { PillToggle(listOf("Nhà", "Sưu tập", "Tiến hoá", "Túi đồ"), section, { section = it }) }
        when (section) {
            0 -> {
                item { PetHome(repo, cat, l) { reload++ } }
                item { StreakCard(l) }
                item { SectionHeader("Thành tựu", "Lịch sử thưởng", onHistory) }
                item { AchievementsCard(l.achievements) }
            }
            1 -> item { CollectionSection(repo, cat, l) { reload++ } }
            2 -> item { EvolutionSection(cat, l) }
            else -> item { InventorySection(repo, cat, l) { reload++ } }
        }
    }
}

@Composable
fun LoadingState() {
    Box(Modifier.fillMaxSize().background(Wimm.colors.ivory), contentAlignment = Alignment.Center) {
        androidx.compose.material3.CircularProgressIndicator(color = Wimm.colors.emerald)
    }
}

@Composable
fun ErrorState(title: String, detail: String, onRetry: () -> Unit) {
    val c = Wimm.colors
    Column(Modifier.fillMaxSize().background(c.ivory).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = c.inkMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep)) { Text("Thử lại") }
    }
}

// ---------------------------------------------------------------- A. Pet Home

@Composable
private fun PetHome(repo: Repository, cat: Catalog, l: LifeSnapshot, onChanged: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val ctl = remember { PetController() }
    var expression by remember { mutableStateOf("relaxed") }
    var sleeping by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    val legendHeight = 2.45f // khung cố định: thú nhỏ ở Baby và lớn dần khi tiến hoá
    LaunchedEffect(l.pet.id) { ctl.play("wave"); expression = "happy" }
    PremiumCard(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(330.dp)) {
            RoomBackground(l.room, Modifier.fillMaxSize())
            Pet3D(
                l.pet, l.stage.id, l.equipped, cat, Modifier.fillMaxSize(), ctl,
                furniture = l.furniture, frameHeight = legendHeight,
                onTap = { ctl.play("jump"); expression = listOf("happy", "excited", "affectionate", "curious").random(); sleeping = false },
            )
            Text(
                Vi.expression(expression), style = MaterialTheme.typography.labelMedium, color = c.goldDeep,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(CircleShape).background(c.card.copy(alpha = 0.9f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Text(
                "Kéo để xoay · chạm để chơi", style = MaterialTheme.typography.labelSmall, color = c.inkMuted,
                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
            )
        }
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.petName, style = MaterialTheme.typography.titleLarge, color = c.ink)
                IconButton(onClick = { rename = true }) { Icon(Icons.Default.Edit, "Đổi tên", tint = c.inkMuted, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.weight(1f))
                Text("${Vi.species(l.pet.species)} · ${Vi.evolution(l.stage.evolutionName)}", style = MaterialTheme.typography.labelLarge, color = c.emerald)
            }
            Text("Cấp thú cưng ${l.petLevel.level}", style = MaterialTheme.typography.labelLarge, color = c.ink)
            XpBar(l.petLevel)
            val next = l.pet.stages.firstOrNull { it.minLevel > l.petLevel.level }
            Text(
                next?.let { "Tiến hoá tiếp: ${Vi.evolution(it.evolutionName)} ở cấp ${it.minLevel}" } ?: "Đã đạt giai đoạn cao nhất",
                style = MaterialTheme.typography.bodySmall, color = c.goldDeep, modifier = Modifier.padding(top = 4.dp),
            )
            Text("Cấp người chơi ${l.player.level} · ${l.wallet.xp} XP tổng", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InteractButton("Vuốt ve", Icons.Default.Favorite, Modifier.weight(1f)) { ctl.play("jump"); expression = "affectionate"; sleeping = false }
                InteractButton("Vẫy tay", Icons.Default.WavingHand, Modifier.weight(1f)) { ctl.play("wave"); expression = "happy"; sleeping = false }
                InteractButton("Chơi", Icons.Default.SportsEsports, Modifier.weight(1f)) { ctl.play("cheer"); expression = "excited"; sleeping = false }
                InteractButton(if (sleeping) "Thức dậy" else "Ngủ", Icons.Default.Bedtime, Modifier.weight(1f)) {
                    sleeping = !sleeping
                    if (sleeping) { ctl.restClip = "sleep"; ctl.play("sleep"); expression = "sleepy" } else { ctl.restClip = "idle"; ctl.play("wave"); expression = "happy" }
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
                    scope.launch { repo.setProfile("nick:${l.pet.id}", name.trim().ifBlank { l.pet.name.get() }); onChanged() }
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { rename = false }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun InteractButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = Wimm.colors
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(c.emeraldSoft).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = c.emerald, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.ink)
    }
}

@Composable
fun GemBadge(gems: Int) {
    val c = Wimm.colors
    Row(Modifier.clip(CircleShape).background(c.goldSoft).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Diamond, "Gem", tint = c.gold, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("$gems", style = MoneyStyle.copy(fontWeight = FontWeight.Bold), color = c.goldDeep)
    }
}

@Composable
fun XpBar(level: LevelInfo) {
    val c = Wimm.colors
    val frac = if (level.maxed) 1f else level.xpIntoLevel.toFloat() / level.xpForNext
    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(10.dp).clip(CircleShape).background(c.outline)) {
        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(c.gold, Color(0xFFDDB45A)))))
    }
    Text(
        if (level.maxed) "Cấp tối đa" else "${level.xpIntoLevel} / ${level.xpForNext} XP tới cấp ${level.level + 1}",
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
                Box(
                    Modifier.size(18.dp).clip(CircleShape).background(if (d in l.activeDays) c.emerald else c.outline)
                        .then(if (i == 0) Modifier.border(1.5.dp, c.gold, CircleShape) else Modifier),
                )
            }
        }
        Text("14 ngày gần nhất · mỗi tuần được nghỉ 1 ngày mà không mất chuỗi", style = MaterialTheme.typography.labelSmall, color = c.inkMuted, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun AchievementsCard(list: List<AchievementState>) {
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth()) {
        list.forEachIndexed { i, a ->
            if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 64.dp))
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val got = a.earnedAt != null
                IconBadge(Icons.Default.EmojiEvents, if (got) c.goldDeep else c.inkMuted, if (got) c.goldSoft else c.outline, 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.def.title, style = MaterialTheme.typography.titleSmall, color = if (got) c.ink else c.inkMuted)
                    Text(a.def.description, style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                }
                Text(a.earnedAt?.let { date(it) } ?: "+${a.def.gems} Gem", style = MaterialTheme.typography.labelSmall, color = if (got) c.emerald else c.goldDeep)
            }
        }
    }
}

// ---------------------------------------------------------------- C. Pet Collection

@Composable
private fun CollectionSection(repo: Repository, cat: Catalog, l: LifeSnapshot, onChanged: () -> Unit) {
    val c = Wimm.colors
    var open by remember { mutableStateOf<CharacterDef?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("${l.unlocked.size}/${cat.characters.size} bạn đồng hành đã mở khoá", style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
        cat.characters.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { ch ->
                    val unlocked = ch.id in l.unlocked
                    PremiumCard(Modifier.weight(1f), padding = 10.dp, onClick = { open = ch }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CharacterPortrait(ch, 84.dp, locked = !unlocked)
                            if (!unlocked) Icon(Icons.Default.Lock, "Chưa mở khoá", tint = c.inkMuted, modifier = Modifier.align(Alignment.TopEnd).size(16.dp))
                            if (ch.id == l.pet.id) Icon(Icons.Default.CheckCircle, "Đang đồng hành", tint = c.emerald, modifier = Modifier.align(Alignment.TopEnd).size(18.dp))
                        }
                        Text(ch.name.get(), style = MaterialTheme.typography.titleSmall, color = c.ink, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        Text(Vi.rarity(ch.rarity), style = MaterialTheme.typography.labelSmall, color = rarityColor(ch.rarity), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    open?.let { ch -> CharacterSheet(repo, cat, l, ch, onClose = { open = null }, onChanged = onChanged) }
}

@Composable
private fun rarityColor(r: String): Color = when (r) {
    "legendary" -> Wimm.colors.goldDeep
    "epic" -> Color(0xFF7B5EA7)
    "rare" -> Color(0xFF2F6FA3)
    "uncommon" -> Wimm.colors.emerald
    else -> Wimm.colors.inkMuted
}

@Composable
private fun CharacterSheet(repo: Repository, cat: Catalog, l: LifeSnapshot, ch: CharacterDef, onClose: () -> Unit, onChanged: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val unlocked = ch.id in l.unlocked
    val ctl = remember { PetController() }
    LaunchedEffect(ch.id) { ctl.play("wave") }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            when {
                ch.id == l.pet.id -> TextButton(onClick = onClose) { Text("Đang đồng hành") }
                unlocked -> Button(
                    onClick = {
                        scope.launch {
                            if (repo.selectPet(ch, cat)) {
                                Praise.show("${ch.name.get()} sẽ đồng hành cùng bạn!", Mood.EXCITED)
                                onChanged()
                            }
                            onClose()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                ) { Text("Chọn làm bạn đồng hành") }
                else -> TextButton(onClick = onClose) { Text("Đóng") }
            }
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(20.dp))) {
                    RoomBackground("room_ivory", Modifier.fillMaxSize())
                    Pet3D(ch, "baby", ch.defaultEquipment, cat, Modifier.fillMaxSize(), ctl)
                }
                Spacer(Modifier.height(10.dp))
                Text(ch.name.get(), style = MaterialTheme.typography.headlineSmall, color = c.ink)
                Text("${Vi.species(ch.species)} · ${Vi.rarity(ch.rarity)}", style = MaterialTheme.typography.labelLarge, color = rarityColor(ch.rarity))
                Spacer(Modifier.height(6.dp))
                Text(Vi.description(ch), style = MaterialTheme.typography.bodyMedium, color = c.inkMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (unlocked) c.emeraldSoft else c.goldSoft).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (unlocked) Icons.Default.CheckCircle else Icons.Default.Lock, null, tint = if (unlocked) c.emerald else c.goldDeep, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (unlocked) "Đã mở khoá" else Life.unlockText(ch), style = MaterialTheme.typography.bodySmall, color = c.ink)
                }
                if (ch.xpMultiplier > 1.0) Text("Hệ số XP ×${ch.xpMultiplier}", style = MaterialTheme.typography.labelSmall, color = c.inkMuted, modifier = Modifier.padding(top = 6.dp))
            }
        },
    )
}

// ---------------------------------------------------------------- D. Evolution

@Composable
private fun EvolutionSection(cat: Catalog, l: LifeSnapshot) {
    val c = Wimm.colors
    var preview by remember(l.pet.id) { mutableStateOf(l.stage.id) }
    val ctl = remember { PetController() }
    LaunchedEffect(preview) { ctl.play("cheer") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PremiumCard(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(260.dp)) {
                RoomBackground(l.room, Modifier.fillMaxSize())
                Pet3D(l.pet, preview, l.equipped, cat, Modifier.fillMaxSize(), ctl, frameHeight = 2.45f)
            }
            Text(
                "Xem trước: ${Vi.evolution(l.pet.stages.first { it.id == preview }.evolutionName)}",
                style = MaterialTheme.typography.labelLarge, color = c.ink, modifier = Modifier.padding(14.dp),
            )
        }
        Text("${l.petName} lớn lên theo cấp thú cưng (hiện tại cấp ${l.petLevel.level}). Chạm vào từng giai đoạn để xem trước.", style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
        PremiumCard(Modifier.fillMaxWidth()) {
            l.pet.stages.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = c.outline, modifier = Modifier.padding(start = 64.dp))
                val reached = l.petLevel.level >= s.minLevel
                val current = s.id == l.stage.id
                Row(Modifier.fillMaxWidth().clickable { preview = s.id }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(if (current) c.emeraldDeep else if (reached) c.emeraldSoft else c.outline),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", color = if (current) Color.White else c.ink, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Vi.evolution(s.evolutionName), style = MaterialTheme.typography.titleSmall, color = c.ink)
                        Text(
                            "Cấp ${s.minLevel}" + (if (s.maxLevel < 999) "–${s.maxLevel}" else "+") + " · kích thước ×${s.scale}",
                            style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                        )
                    }
                    Text(
                        when { current -> "Hiện tại"; reached -> "Đã đạt"; else -> "Cần cấp ${s.minLevel}" },
                        style = MaterialTheme.typography.labelMedium, color = if (current) c.emerald else if (reached) c.inkMuted else c.goldDeep,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- E. Inventory

@Composable
private fun InventorySection(repo: Repository, cat: Catalog, l: LifeSnapshot, onChanged: () -> Unit) {
    val c = Wimm.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var petModel by remember(l.pet.id, l.stage.id) { mutableStateOf<Model?>(null) }
    LaunchedEffect(l.pet.id, l.stage.id) {
        petModel = runCatching { AssetCache.model(ctx, l.pet.stageModels.getValue(l.stage.id)) }.getOrNull()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PillToggle(listOf("Trang phục", "Nội thất", "Nền phòng"), tab, { tab = it })
        Text("Gem: ${l.wallet.gems} · Cấp người chơi ${l.player.level}. Gem không có giá trị tiền thật.", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
        if (tab == 2) {
            Life.ROOMS.forEach { r ->
                val owned = r.id in l.ownedRooms
                PremiumCard(Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        val err = if (owned) null else repo.buyRoom(r)
                        if (err == null) { repo.setProfile("room", r.id); onChanged() } else message = err
                    }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoomBackground(r.id, Modifier.size(width = 96.dp, height = 64.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(r.name, style = MaterialTheme.typography.titleSmall, color = c.ink, modifier = Modifier.weight(1f))
                        Text(
                            when { r.id == l.room -> "Đang dùng"; owned -> "Dùng"; else -> "${r.price} Gem" },
                            style = MaterialTheme.typography.labelLarge, color = if (r.id == l.room) c.emerald else c.goldDeep,
                            modifier = Modifier.padding(end = 14.dp),
                        )
                    }
                }
            }
        } else {
            cat.items.filter { if (tab == 0) it.wearable else !it.wearable }
                .forEach { item -> ItemCard(repo, cat, l, item, petModel, onMessage = { message = it }, onChanged = onChanged) }
        }
    }
    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
}

@Composable
private fun ItemCard(repo: Repository, cat: Catalog, l: LifeSnapshot, item: ItemDef, petModel: Model?, onMessage: (String) -> Unit, onChanged: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    val owned = item.id in l.ownedItems
    val levelOk = l.player.level >= item.unlockLevel
    val equipped = item.id in l.equipped
    val placed = item.id in l.furniture
    PremiumCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).background(c.ivory), contentAlignment = Alignment.Center) {
                ItemThumb(item, petModel, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(Vi.itemName(item), style = MaterialTheme.typography.titleSmall, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Vi.category(item.category)} · ${Vi.slot(item.slot)} · ${Vi.rarity(item.rarity)}", style = MaterialTheme.typography.labelSmall, color = rarityColor(item.rarity))
                Text(
                    when { owned -> "Đã sở hữu"; !levelOk -> "Mở khoá ở cấp ${item.unlockLevel}"; item.price == 0 -> "Miễn phí"; else -> "${item.price} Gem" },
                    style = MaterialTheme.typography.bodySmall, color = if (owned) c.emerald else c.goldDeep,
                )
                if (!item.hasRealModel) Text("Hình tạm · chờ mô hình chính thức", style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
            }
            val label: String
            val action: (suspend () -> Unit)?
            when {
                !owned && !levelOk -> { label = "Cấp ${item.unlockLevel}"; action = null }
                !owned -> { label = "Mua"; action = { repo.buyItem(item, cat)?.let(onMessage) ?: Praise.show("Đã có ${Vi.itemName(item)}!", Mood.EXCITED) } }
                item.wearable && equipped -> { label = "Tháo"; action = { repo.unequip(l.pet.id, item.id) } }
                item.wearable -> { label = "Mặc"; action = { repo.equip(l.pet, item, cat)?.let(onMessage) } }
                item.placeable && placed -> { label = "Cất"; action = { repo.setPlaced(item.id, false) } }
                item.placeable -> { label = "Đặt"; action = { repo.setPlaced(item.id, true) } }
                else -> { label = "Sưu tầm"; action = null }
            }
            if (action == null) Text(label, style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            else Button(
                onClick = { scope.launch { action(); onChanged() } },
                colors = ButtonDefaults.buttonColors(containerColor = if (label == "Tháo" || label == "Cất") c.inkMuted else c.emeraldDeep),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) { Text(label) }
        }
    }
}

/** Ảnh thu nhỏ 3D của vật phẩm (icon trong gói hiện là hình giữ chỗ giống nhau). */
@Composable
private fun ItemThumb(item: ItemDef, pet: Model?, modifier: Modifier) {
    val model = remember(item.id, pet) {
        pet?.let { if (item.wearable) ItemMeshes.wearable(item.id, it) else ItemMeshes.furniture(item.id, it.bounds.sizeY) }
    }
    val renderer = remember { PetRenderer() }
    if (model == null) {
        Icon(if (item.id == "outfit_signature_scarf") Icons.Default.Star else Icons.Default.EmojiEvents, null, tint = Wimm.colors.gold)
        return
    }
    Canvas(modifier.padding(6.dp)) {
        val b = model.bounds
        val pad = (b.maxY - b.minY) * 0.1f
        val frame = Bounds(b.minX - pad, b.minY - pad, b.minZ, b.maxX + pad, b.maxY + pad, b.maxZ)
        drawIntoCanvas {
            renderer.draw(it.nativeCanvas, size.width, size.height, listOf(SceneObject(model, followsPet = false, cull = false)), PetPose(), -0.5f, 0.25f, frame, b.cx, b.cz)
        }
    }
}

// ================================================================ Tab Nhiệm vụ (Mission Center)

@Composable
fun MissionsScreen(repo: Repository, refreshKey: Int, onDisabled: () -> Unit) {
    val c = Wimm.colors
    val ctx = LocalContext.current
    val cat = remember { Catalog.get(ctx) }
    val scope = rememberCoroutineScope()
    val external by DataEvents.changes.collectAsState()
    var life by remember { mutableStateOf<LifeSnapshot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var celebrate by remember { mutableStateOf<Pair<MissionState, ClaimResult>?>(null) }
    LaunchedEffect(refreshKey, external, reload) {
        runCatching { loadLife(repo, cat) }.onSuccess { life = it; error = null }.onFailure { error = it.message ?: "Lỗi" }
    }
    error?.let { e -> ErrorState("Không tải được nhiệm vụ", e) { reload++ }; return }
    val l = life ?: run { LoadingState(); return }
    if (!l.activated) {
        LifeOnboarding(repo, onDone = { reload++ }, onLater = { AppSettings.updateLifeEnabled(false); onDisabled() })
        return
    }
    val onClaim: (MissionState) -> Unit = { m ->
        scope.launch {
            val r = repo.claim(m.key, cat)
            if (r.granted) celebrate = m to r
            reload++
        }
    }
    val groups = listOf("daily" to "Hằng ngày", "weekly" to "Hằng tuần", "monthly" to "Hằng tháng", "milestone" to "Cột mốc", "unlock" to "Mở khoá bạn đồng hành")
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
                    PetAvatar(56.dp, l.room)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Người chơi cấp ${l.player.level}", style = MaterialTheme.typography.titleSmall, color = c.ink)
                        XpBar(l.player)
                    }
                }
            }
        }
        for ((cad, title) in groups) {
            val list = l.missions.filter { it.def.cadence == cad }
            if (list.isEmpty()) continue
            item { Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.padding(top = 8.dp)) }
            items(list, key = { it.key }) { MissionCard(it, cat, onClaim) }
        }
        item {
            Text(
                "Giới hạn thưởng mỗi ngày: ${cat.economy.dailyXpCap} XP · ${cat.economy.dailyGemCap} Gem. " +
                    "Nhiệm vụ được xác nhận bằng dữ liệu thật: giao dịch bạn tự tạo (đã xoá thì không tính), xem Tổng kết/Ngân sách ít nhất 5 giây, " +
                    "góp vào mục tiêu và Quyết toán. Không thưởng theo số tiền chi, không thưởng việc vay nợ. XP và Gem không phải tiền thật.",
                style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    celebrate?.let { (m, r) -> ClaimCelebration(cat, l, m, r) { celebrate = null } }
}

@Composable
fun MissionCard(m: MissionState, cat: Catalog, onClaim: (MissionState) -> Unit) {
    val c = Wimm.colors
    val locked = m.status == MissionStatus.LOCKED
    PremiumCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val unlockChar = m.unlocksCharacter?.let { cat.character(it) }
            if (unlockChar != null) CharacterPortrait(unlockChar, 40.dp, locked = m.status != MissionStatus.CLAIMED)
            else IconBadge(
                when (m.status) { MissionStatus.LOCKED -> Icons.Default.Lock; MissionStatus.CLAIMED -> Icons.Default.CheckCircle; else -> Icons.Default.Star },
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
                MissionStatus.COMPLETED -> Button(onClick = { onClaim(m) }, colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep), contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Nhận") }
                MissionStatus.CLAIMED -> Text("Đã nhận", style = MaterialTheme.typography.labelMedium, color = c.emerald)
                else -> Column(horizontalAlignment = Alignment.End) {
                    if (m.unlocksCharacter != null) Text("Bạn mới", style = MaterialTheme.typography.labelMedium, color = c.goldDeep)
                    if (m.def.xp > 0) Text("+${m.def.xp} XP", style = MaterialTheme.typography.labelMedium, color = c.goldDeep)
                    if (m.def.gems > 0) Text("+${m.def.gems} Gem", style = MaterialTheme.typography.labelSmall, color = c.goldDeep)
                }
            }
        }
    }
}

/** Hiệu ứng nhận thưởng: thú cổ vũ; lên cấp / tiến hoá / mở khoá bạn mới có lời chúc riêng. */
@Composable
private fun ClaimCelebration(cat: Catalog, l: LifeSnapshot, m: MissionState, r: ClaimResult, onDismiss: () -> Unit) {
    val c = Wimm.colors
    val ctl = remember { PetController() }
    val newChar = r.unlockedCharacter?.let { cat.character(it) }
    val shown = newChar ?: l.pet
    val stage = if (newChar != null) "baby" else r.stageAfter.ifEmpty { l.stage.id }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        ctl.play(if (r.evolved || r.petLevelAfter > r.petLevelBefore) "level_up" else if (newChar != null) "celebrate" else "cheer")
        glow.animateTo(1f, tween(700))
    }
    val title = when {
        newChar != null -> "Chào mừng ${newChar.name.get()}!"
        r.evolved -> "Tiến hoá: ${Vi.evolution(shown.stages.first { it.id == r.stageAfter }.evolutionName)}!"
        r.petLevelAfter > r.petLevelBefore -> "${l.petName} lên cấp ${r.petLevelAfter}!"
        else -> "Hoàn thành nhiệm vụ!"
    }
    val body = buildString {
        append(m.def.title)
        if (m.def.xp > 0 || m.def.gems > 0) append(" · +${m.def.xp} XP" + if (m.def.gems > 0) " · +${m.def.gems} Gem" else "")
        if (r.capped) append("\nĐã đạt giới hạn thưởng hôm nay — phần vượt không được cộng.")
        if (r.playerLevelAfter > r.playerLevelBefore) append("\nBạn đã lên cấp người chơi ${r.playerLevelAfter}.")
        if (r.evolved) append("\nMỗi thói quen tốt giúp ${l.petName} lớn thêm một chút.")
        if (newChar != null) append("\nBạn có thể chọn ${newChar.name.get()} trong mục Sưu tập.")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tuyệt!") } },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)).scale(0.9f + 0.1f * glow.value)) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(Brush.radialGradient(listOf(Color(0xFFF6E7BF).copy(alpha = glow.value), c.ivory), center = Offset(size.width / 2, size.height / 2), radius = size.width * 0.6f))
                    }
                    Pet3D(shown, stage, if (newChar != null) newChar.defaultEquipment else l.equipped, cat, Modifier.fillMaxSize(), ctl, interactive = false)
                }
                Spacer(Modifier.height(8.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, color = c.ink, textAlign = TextAlign.Center)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = c.inkMuted, textAlign = TextAlign.Center)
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
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, tint = c.gold, modifier = Modifier.size(20.dp))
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

@Composable
fun PetStrip(l: LifeSnapshot, balanceNegative: Boolean, onOpen: () -> Unit) {
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth(), padding = 14.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PetAvatar(56.dp, l.room)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.petName, style = MaterialTheme.typography.titleSmall, color = c.ink)
                    Text("  ·  Cấp ${l.petLevel.level} · ${Vi.evolution(l.stage.evolutionName)}", style = MaterialTheme.typography.labelMedium, color = c.emerald)
                }
                XpBar(l.petLevel)
                Text(
                    when {
                        balanceNegative -> "Không sao cả. Mình cùng đi từng bước một."
                        l.claimable > 0 -> "Bạn có ${l.claimable} phần thưởng đang chờ nhận!"
                        else -> "Mỗi thói quen tốt là một bước tiến."
                    },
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
            Icon(Icons.Default.LocalFireDepartment, null, tint = c.gold, modifier = Modifier.size(18.dp))
            Text(" ${l.streak} ngày", style = MaterialTheme.typography.labelLarge, color = c.goldDeep)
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
            ActivePetPortrait(64.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Khám phá WIMM LIFE", style = MaterialTheme.typography.titleSmall, color = c.ink)
                Text("Nuôi thú cưng 3D bằng thói quen tài chính tốt. Miễn phí, không áp lực.", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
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
        QuickLink(t("Ngân sách"), Icons.Default.PieChart, Modifier.weight(1f), onBudget)
        QuickLink(t("Mục tiêu"), Icons.Default.Flag, Modifier.weight(1f), onGoals)
        QuickLink(t("Sổ nợ"), Icons.Default.Handshake, Modifier.weight(1f), onDebts)
    }
}

@Composable
private fun QuickLink(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = Wimm.colors
    PremiumCard(modifier, shape = RoundedCornerShape(18.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = c.emerald, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = c.ink, fontSize = 13.sp)
        }
    }
}
