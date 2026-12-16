package com.chitieu.app.ui

import com.chitieu.app.t
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.BudgetStatus
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.GameEvent
import com.chitieu.app.data.Goal
import com.chitieu.app.data.Repository
import com.chitieu.app.data.budgetStatus
import com.chitieu.app.data.contribute
import com.chitieu.app.data.deleteGoal
import com.chitieu.app.data.goals
import com.chitieu.app.data.recordEvent
import com.chitieu.app.data.saveGoal
import com.chitieu.app.data.setBudget
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ô nhập số tiền dùng chung. */
@Composable
fun AmountField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val currency = AppSettings.currency
    OutlinedTextField(
        value, { onChange(cleanAmountInput(it, currency)) },
        label = { Text("$label (${currency.symbol})") },
        singleLine = true,
        textStyle = MoneyStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Wimm.colors.ink),
        visualTransformation = AmountTransformation(currency),
        keyboardOptions = KeyboardOptions(keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun Bar(fraction: Float, over: Boolean) {
    val c = Wimm.colors
    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(if (over) c.expenseSoft else c.outline)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(if (over) c.expense else c.emerald))
    }
}

// ================================================================ Ngân sách

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(repo: Repository, onBack: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<BudgetStatus?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        status = repo.budgetStatus()
        status?.let { input = minorToAmount(it.monthly, AppSettings.currency) }
        loaded = true
    }
    // Rà soát ngân sách: tính khi ở lại màn hình ít nhất 5 giây
    LaunchedEffect(Unit) { delay(5_000); repo.recordEvent(GameEvent.BUDGET_VIEWED) }

    Scaffold(
        containerColor = c.ivory,
        topBar = {
            TopAppBar(
                title = { Text(t("Ngân sách")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ivory),
            )
        },
    ) { padding ->
        if (!loaded) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            status?.let { s ->
                item {
                    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                        Text(t("Tháng này"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${money(s.spentMonth)} / ${money(s.monthly)}",
                            style = MoneyStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold), color = c.ink,
                        )
                        Spacer(Modifier.height(8.dp))
                        Bar(s.spentMonth.toFloat() / s.monthly, s.spentMonth > s.monthly)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (s.spentMonth <= s.monthly) t("Còn {0} cho {1} ngày · khoảng {2}/ngày", money(s.monthly - s.spentMonth), s.daysLeft, money(s.dailyRemaining))
                            else t("Đã chi nhiều hơn dự kiến {0}. Không sao, mình điều chỉnh kế hoạch nhé.", money(s.spentMonth - s.monthly)),
                            style = MaterialTheme.typography.bodyMedium, color = c.inkMuted,
                        )
                    }
                }
                item {
                    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                        Text(t("Hôm nay"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${money(s.spentToday)} / ${money(s.daily)}",
                            style = MoneyStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = c.ink,
                        )
                        Spacer(Modifier.height(8.dp))
                        Bar(if (s.daily == 0L) 0f else s.spentToday.toFloat() / s.daily, s.spentToday > s.daily)
                        Text(
                            t("Ngân sách ngày = ngân sách tháng ÷ số ngày trong tháng"),
                            style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            item {
                PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                    Text(if (status == null) t("Đặt ngân sách chi tiêu tháng") else t("Điều chỉnh ngân sách"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                    Text(
                        t("Bạn tự chọn con số phù hợp với mình. Thay đổi áp dụng cho nhiệm vụ WIMM LIFE từ ngày mai."),
                        style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    AmountField(input, { input = it }, t("Ngân sách tháng"))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val v = amountToMinor(input) ?: 0
                                if (v > 0) scope.launch {
                                    repo.setBudget(v)
                                    Praise.show(t("Bạn vừa lên kế hoạch chi tiêu thật chu đáo."), Mood.PROUD)
                                    DataEvents.bump(); reload++
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                        ) { Text(t("Lưu")) }
                        if (status != null) OutlinedButton(
                            onClick = { scope.launch { repo.setBudget(0); input = ""; DataEvents.bump(); reload++ } },
                            modifier = Modifier.weight(1f),
                        ) { Text(t("Tắt ngân sách")) }
                    }
                }
            }
        }
    }
}

// ================================================================ Mục tiêu tiết kiệm

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsScreen(repo: Repository, onBack: () -> Unit) {
    val c = Wimm.colors
    val scope = rememberCoroutineScope()
    var goals by remember { mutableStateOf<List<Goal>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var contributeTo by remember { mutableStateOf<Goal?>(null) }
    var deleting by remember { mutableStateOf<Goal?>(null) }
    LaunchedEffect(reload) { goals = repo.goals() }

    Scaffold(
        containerColor = c.ivory,
        topBar = {
            TopAppBar(
                title = { Text(t("Mục tiêu tiết kiệm")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) } },
                actions = { IconButton(onClick = { adding = true }) { Icon(Icons.Default.Add, t("Thêm mục tiêu")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ivory),
            )
        },
    ) { padding ->
        val list = goals ?: return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    t("Góp vào mục tiêu là để dành một phần số dư cho mục tiêu đó. Thu, chi và số dư của bạn không thay đổi."),
                    style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                )
            }
            if (list.isEmpty()) item {
                PremiumCard(Modifier.fillMaxWidth(), padding = 24.dp) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconBadge(Icons.Default.Flag, c.goldDeep, c.goldSoft, 52.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(t("Chưa có mục tiêu"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Text(t("Ví dụ: Quỹ dự phòng, Vé máy bay về Việt Nam…"), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { adding = true }, colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep)) { Text(t("Tạo mục tiêu")) }
                    }
                }
            }
            items(list, key = { it.id }) { g ->
                PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Default.Flag, c.goldDeep, c.goldSoft, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, color = c.ink)
                            g.deadline?.let { Text(t("Hạn {0}", date(it)), style = MaterialTheme.typography.bodySmall, color = c.inkMuted) }
                        }
                        IconButton(onClick = { deleting = g }) { Icon(Icons.Default.Delete, t("Xoá"), tint = c.inkMuted) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${money(g.saved)} / ${money(g.target)}",
                        style = MoneyStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = c.ink,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(c.outline)) {
                        Box(Modifier.fillMaxWidth(g.progress).fillMaxHeight().clip(CircleShape).background(c.gold))
                    }
                    Text(
                        if (g.reached) t("Đã đạt mục tiêu!") else t("{0}% · còn {1}", (g.progress * 100).toInt(), money(g.target - g.saved)),
                        style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { contributeTo = g },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = c.emeraldDeep),
                    ) { Text(t("Góp thêm")) }
                }
            }
        }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        var target by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(t("Mục tiêu mới")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(t("Tên mục tiêu")) }, singleLine = true)
                    AmountField(target, { target = it }, t("Số tiền cần"))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = amountToMinor(target) ?: 0
                    if (name.isNotBlank() && v > 0) {
                        adding = false
                        scope.launch {
                            repo.saveGoal(Goal(name = name.trim(), target = v, createdAt = System.currentTimeMillis(), deadline = null))
                            DataEvents.bump(); reload++
                        }
                    }
                }) { Text(t("Tạo")) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(t("Hủy")) } },
        )
    }
    contributeTo?.let { g ->
        var amount by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { contributeTo = null },
            title = { Text(t("Góp vào \"{0}\"", g.name)) },
            text = { AmountField(amount, { amount = it }, t("Số tiền")) },
            confirmButton = {
                TextButton(onClick = {
                    val v = amountToMinor(amount) ?: 0
                    if (v > 0) {
                        contributeTo = null
                        scope.launch {
                            repo.contribute(g.id, v)
                            val after = g.saved + v
                            Praise.show(
                                if (g.saved < g.target / 2 && after >= g.target / 2) t("Mục tiêu \"{0}\" đã đạt 50%!", g.name)
                                else t("Những bước nhỏ tạo nên tiến bộ lớn."),
                                Mood.PROUD,
                            )
                            DataEvents.bump(); reload++
                        }
                    }
                }) { Text(t("Góp")) }
            },
            dismissButton = { TextButton(onClick = { contributeTo = null }) { Text(t("Hủy")) } },
        )
    }
    deleting?.let { g ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(t("Xoá mục tiêu \"{0}\"?", g.name)) },
            text = { Text(t("Lịch sử góp của mục tiêu này sẽ bị xoá. Thu chi không bị ảnh hưởng.")) },
            confirmButton = {
                TextButton(onClick = { deleting = null; scope.launch { repo.deleteGoal(g.id); DataEvents.bump(); reload++ } }) {
                    Text(t("Xoá"), color = c.expense)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("Hủy")) } },
        )
    }
}
