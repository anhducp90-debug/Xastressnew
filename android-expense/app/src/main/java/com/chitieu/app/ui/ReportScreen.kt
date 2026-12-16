package com.chitieu.app.ui

import com.chitieu.app.t
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.DataEvents
import com.chitieu.app.data.FinancialHealth
import com.chitieu.app.data.Repository
import com.chitieu.app.data.recordEvent
import kotlin.math.abs

@Composable
fun ReportScreen(repo: Repository, initialKind: ReportKind = ReportKind.WEEK) {
    val c = Wimm.colors
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val external by DataEvents.changes.collectAsState()
    val range = remember(kind, offset) { ReportRange.ofTime(kind, System.currentTimeMillis()).shift(offset) }
    var report by remember { mutableStateOf<Report?>(null) }
    var trend by remember { mutableStateOf<List<Pair<ReportRange, Pair<Long, Long>>>>(emptyList()) }
    var health by remember { mutableStateOf<FinancialHealth.Score?>(null) }
    LaunchedEffect(external) { health = FinancialHealth.load(repo) }
    // Xem tổng kết ít nhất 5 giây mới được tính là "rà soát" (WIMM LIFE)
    LaunchedEffect(kind) {
        kotlinx.coroutines.delay(5_000)
        repo.recordEvent(if (kind == ReportKind.WEEK) com.chitieu.app.data.GameEvent.REPORT_WEEK_VIEWED else com.chitieu.app.data.GameEvent.REPORT_VIEWED)
        DataEvents.bump()
    }
    LaunchedEffect(range, external) {
        report = ReportBuilder.load(repo, range)
        trend = ReportBuilder.trend(repo, range)
    }

    LazyColumn(
        Modifier.fillMaxSize().background(c.ivory),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding().padding(top = 16.dp)) {
                Text(t("Tiền đi đâu mất rồi?"), style = MaterialTheme.typography.headlineMedium, color = c.ink)
                Text(t("Where did my money go · Tổng kết tự động"), style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
                Spacer(Modifier.height(16.dp))
                PillToggle(
                    options = ReportKind.entries.map { it.label },
                    selected = kind.ordinal,
                    onSelect = { kind = ReportKind.entries[it]; offset = 0 },
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { offset-- }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, t("Trước"), tint = c.ink)
                    }
                    Text(
                        (if (offset == 0) (if (kind == ReportKind.WEEK) t("Tuần này · ") else t("Tháng này · ")) else "") + range.title(),
                        style = MaterialTheme.typography.titleMedium,
                        color = c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { offset++ }, enabled = offset < 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, t("Sau"), tint = if (offset < 0) c.ink else c.outline)
                    }
                }
            }
        }
        val r = report ?: return@LazyColumn

        // 1. Bạn đã kiếm được bao nhiêu?
        item { EarnedCard(r) }

        // Sức khỏe tài chính (30 ngày gần nhất)
        health?.let { h -> item { HealthCard(h) } }

        // 2. Tiền đã đi đâu?
        item {
            PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                Text(t("Tiền đã đi đâu?"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                Spacer(Modifier.height(4.dp))
                if (r.byCategory.isEmpty()) {
                    Muted(if (kind == ReportKind.WEEK) t("Chưa có khoản chi nào trong tuần này.") else t("Chưa có khoản chi nào trong tháng này."))
                } else {
                    val max = r.byCategory.first().amount.coerceAtLeast(1)
                    r.byCategory.forEach { ca ->
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(ca.category.icon, c.expense, c.expenseSoft, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row {
                                    Text(ca.category.label, style = MaterialTheme.typography.bodyLarge, color = c.ink, modifier = Modifier.weight(1f))
                                    Text(money(ca.amount), style = MoneyStyle.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp), color = c.ink)
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(c.outline)) {
                                        Box(
                                            Modifier.fillMaxWidth(ca.amount.toFloat() / max).fillMaxHeight()
                                                .clip(CircleShape).background(c.chartExpense)
                                        )
                                    }
                                    Text(
                                        "${(ca.amount * 100 / r.expense.coerceAtLeast(1))}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.inkMuted,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(44.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Khoản chi lớn nhất
        item {
            PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                Text(t("Khoản chi lớn nhất"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                Spacer(Modifier.height(12.dp))
                val t = r.largest
                if (t == null) Muted(t("Không có khoản chi.")) else {
                    val cat = categoryOf(t.type, t.note)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(cat.icon, c.expense, c.expenseSoft)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.note.ifBlank { cat.label }, style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${cat.label} · ${dateTime(t.createdAt)}", style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
                        }
                        Text("-" + money(t.amount), style = MoneyStyle.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp), color = c.expense)
                    }
                    if (r.expense > 0) {
                        Spacer(Modifier.height(8.dp))
                        Muted(if (kind == ReportKind.WEEK) t("Chiếm {0}% tổng chi tuần này.", t.amount * 100 / r.expense) else t("Chiếm {0}% tổng chi tháng này.", t.amount * 100 / r.expense))
                    }
                }
            }
        }

        // 4. Nhóm chi tiêu tăng mạnh
        item {
            PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.TrendingUp, null, tint = c.expense, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Nhóm chi tiêu tăng mạnh"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                }
                Spacer(Modifier.height(4.dp))
                when {
                    r.risers.isEmpty() && r.prevExpense == 0L && r.expense > 0 ->
                        Muted(if (kind == ReportKind.WEEK) t("Chưa có dữ liệu tuần trước để so sánh.") else t("Chưa có dữ liệu tháng trước để so sánh."))
                    r.risers.isEmpty() -> Muted(if (kind == ReportKind.WEEK) t("Không nhóm nào tăng so với tuần trước. Tốt lắm!") else t("Không nhóm nào tăng so với tháng trước. Tốt lắm!"))
                    else -> r.risers.forEach { ca ->
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(ca.category.icon, null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(ca.category.label, style = MaterialTheme.typography.bodyLarge, color = c.ink, modifier = Modifier.weight(1f))
                            Column(horizontalAlignment = Alignment.End) {
                                Text("+" + money(ca.increase), style = MoneyStyle.copy(fontWeight = FontWeight.SemiBold), color = c.expense)
                                Text(
                                    percentChange(ca.amount, ca.previous)?.let { if (kind == ReportKind.WEEK) t("↑ {0}% so với tuần trước", it) else t("↑ {0}% so với tháng trước", it) }
                                        ?: (if (kind == ReportKind.WEEK) t("mới so với tuần trước") else t("mới so với tháng trước")),
                                    style = MaterialTheme.typography.labelSmall, color = c.inkMuted,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Tài sản ròng
        item { NetWorthCard(r) }

        // 6. Xu hướng
        item { TrendCard(trend, kind) }
    }
}

@Composable
private fun EarnedCard(r: Report) {
    val c = Wimm.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(c.emeraldDeep, c.forest)))
            .padding(20.dp)
    ) {
        Text(t("Bạn đã kiếm được"), style = MaterialTheme.typography.bodyMedium, color = c.onHeroMuted)
        Text(money(r.income), style = MoneyStyle.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold), color = c.onHero)
        ChangePill(percentChange(r.income, r.prevIncome), r.range.kind, goodWhenUp = true)
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
        Spacer(Modifier.height(14.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text(t("Đã chi"), style = MaterialTheme.typography.bodySmall, color = c.onHeroMuted)
                Text(money(r.expense), style = MoneyStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold), color = c.onHero)
                ChangePill(percentChange(r.expense, r.prevExpense), r.range.kind, goodWhenUp = false)
            }
            Column(Modifier.weight(1f)) {
                Text(t("Chênh lệch"), style = MaterialTheme.typography.bodySmall, color = c.onHeroMuted)
                Text(signedMoney(r.netChange), style = MoneyStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold), color = c.onHero)
                Text(
                    if (r.netChange >= 0) t("Bạn để dành được") else t("Chi nhiều hơn thu"),
                    style = MaterialTheme.typography.labelSmall, color = c.onHeroMuted,
                )
            }
        }
    }
}

/** "↑ 12% so với tuần trước" trên nền thẻ xanh. */
@Composable
private fun ChangePill(pct: Int?, kind: ReportKind, goodWhenUp: Boolean) {
    if (pct == null) {
        Text(if (kind == ReportKind.WEEK) t("Chưa có dữ liệu tuần trước") else t("Chưa có dữ liệu tháng trước"), style = MaterialTheme.typography.labelSmall, color = Wimm.colors.onHeroMuted)
        return
    }
    val up = pct >= 0
    val good = up == goodWhenUp || pct == 0
    Row(
        Modifier.padding(top = 6.dp).clip(CircleShape)
            .background(if (good) Color.White.copy(alpha = 0.14f) else Color(0xFFF7D9D4).copy(alpha = 0.9f))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (up) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, null,
            tint = if (good) Color.White else Color(0xFFB0443C), modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            if (kind == ReportKind.WEEK) t("{0}% so với tuần trước", abs(pct)) else t("{0}% so với tháng trước", abs(pct)),
            style = MaterialTheme.typography.labelSmall,
            color = if (good) Color.White else Color(0xFFB0443C),
        )
    }
}

@Composable
private fun NetWorthCard(r: Report) {
    val c = Wimm.colors
    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Default.Diamond, c.goldDeep, c.goldSoft, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t("Tài sản ròng"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                Text(t("Tổng thu − tổng chi từ khi dùng WIMM"), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            money(r.netWorth),
            style = MoneyStyle.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
            color = if (r.netWorth < 0) c.expense else c.ink,
        )
        Text(
            if (r.range.kind == ReportKind.WEEK) t("{0} trong tuần này", signedMoney(r.netChange)) else t("{0} trong tháng này", signedMoney(r.netChange)),
            style = MaterialTheme.typography.bodyMedium,
            color = if (r.netChange < 0) c.expense else c.income,
        )
    }
}

/**
 * Cột đôi thu/chi theo thời gian. Chạm vào một nhóm cột để xem số liệu.
 * Màu đã qua kiểm tra cho người mù màu; số liệu hiển thị bằng chữ (không chỉ dựa vào màu).
 */
@Composable
private fun TrendCard(data: List<Pair<ReportRange, Pair<Long, Long>>>, kind: ReportKind) {
    val c = Wimm.colors
    var selected by remember(data) { mutableIntStateOf(data.lastIndex) }
    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Text(
            if (kind == ReportKind.WEEK) t("Thu chi {0} tuần gần nhất", data.size) else t("Thu chi {0} tháng gần nhất", data.size),
            style = MaterialTheme.typography.titleMedium, color = c.ink,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendDot(c.chartIncome, t("Thu"))
            Spacer(Modifier.width(16.dp))
            LegendDot(c.chartExpense, t("Chi"))
        }
        val max = data.maxOfOrNull { maxOf(it.second.first, it.second.second) } ?: 0L
        if (max == 0L) {
            Spacer(Modifier.height(8.dp))
            Muted(t("Chưa có dữ liệu."))
            return@PremiumCard
        }
        data.getOrNull(selected)?.let { (r, v) ->
            Spacer(Modifier.height(10.dp))
            Text(r.title(), style = MaterialTheme.typography.labelLarge, color = c.inkMuted)
            Row {
                Text(t("Thu {0}", money(v.first)), style = MoneyStyle.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                Text("   ·   ", color = c.inkMuted)
                Text(t("Chi {0}", money(v.second)), style = MoneyStyle.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            }
        }
        Spacer(Modifier.height(12.dp))
        val outline = c.outline
        val selBg = c.emeraldSoft
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .pointerInput(data) {
                    detectTapGestures { p ->
                        val gw = size.width / data.size
                        selected = (p.x / gw).toInt().coerceIn(0, data.lastIndex)
                    }
                }
        ) {
            val gw = size.width / data.size
            val barW = (gw * 0.26f).coerceAtMost(14.dp.toPx())
            val gap = 2.dp.toPx()
            val base = size.height - 1.dp.toPx()
            val radius = 4.dp.toPx()
            data.forEachIndexed { i, (_, v) ->
                val cx = gw * i + gw / 2
                if (i == selected) {
                    drawRoundRect(selBg, topLeft = Offset(gw * i + 4.dp.toPx(), 0f), size = Size(gw - 8.dp.toPx(), size.height), cornerRadius = CornerRadius(10.dp.toPx()))
                }
                fun bar(x: Float, value: Long, color: Color) {
                    if (value <= 0) return
                    val h = (value.toFloat() / max) * (base - 8.dp.toPx())
                    val top = base - h
                    val r = radius.coerceAtMost(h)
                    val path = Path().apply {
                        moveTo(x, base)
                        lineTo(x, top + r)
                        quadraticTo(x, top, x + r, top)
                        lineTo(x + barW - r, top)
                        quadraticTo(x + barW, top, x + barW, top + r)
                        lineTo(x + barW, base)
                        close()
                    }
                    drawPath(path, color)
                }
                bar(cx - barW - gap / 2, v.first, c.chartIncome)
                bar(cx + gap / 2, v.second, c.chartExpense)
            }
            drawLine(outline, Offset(0f, base), Offset(size.width, base), strokeWidth = 1.dp.toPx())
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            data.forEachIndexed { i, (r, _) ->
                Text(
                    r.shortLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == selected) c.ink else c.inkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clickable { selected = i },
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Wimm.colors.inkMuted)
    }
}

@Composable
fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Wimm.colors.inkMuted, modifier = Modifier.padding(top = 6.dp))
}

/** Công tắc 2–3 lựa chọn dạng viên thuốc (phong cách iOS). */
@Composable
fun PillToggle(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Wimm.colors
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(c.card).padding(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (sel) c.emeraldDeep else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelLarge,
                    color = if (sel) Color.White else c.inkMuted,
                )
            }
        }
    }
}
