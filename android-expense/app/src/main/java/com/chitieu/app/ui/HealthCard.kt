package com.chitieu.app.ui

import com.chitieu.app.t
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.FinancialHealth

@Composable
private fun gradeColor(score: FinancialHealth.Score): Color {
    val c = Wimm.colors
    return when {
        !score.hasData -> c.inkMuted
        score.total >= 60 -> c.income
        score.total >= 40 -> c.gold
        else -> c.expense
    }
}

/** Thẻ đầy đủ: đồng hồ điểm + 4 tiêu chí kèm gợi ý. */
@Composable
fun HealthCard(score: FinancialHealth.Score) {
    val c = Wimm.colors
    val color = gradeColor(score)
    PremiumCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Text(t("Sức khỏe tài chính"), style = MaterialTheme.typography.titleMedium, color = c.ink)
        Text(t("Dựa trên thu, chi, tiết kiệm và nợ · 30 ngày gần nhất"), style = MaterialTheme.typography.bodySmall, color = c.inkMuted)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.BottomCenter) {
            val track = c.outline
            Canvas(Modifier.size(width = 200.dp, height = 110.dp)) {
                val stroke = 14.dp.toPx()
                val d = size.width - stroke
                val topLeft = Offset(stroke / 2, stroke / 2)
                drawArc(track, 180f, 180f, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
                if (score.hasData && score.total > 0) {
                    drawArc(color, 180f, 180f * score.total / 100f, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (score.hasData) "${score.total}" else "–",
                    style = MoneyStyle.copy(fontSize = 40.sp, fontWeight = FontWeight.Bold), color = c.ink,
                )
                Text(score.grade, style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
        Spacer(Modifier.height(12.dp))
        score.parts.forEach { p ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.title, style = MaterialTheme.typography.bodyLarge, color = c.ink, modifier = Modifier.weight(1f))
                Text("${p.points}/${p.max}", style = MoneyStyle.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(c.outline)) {
                Box(Modifier.fillMaxWidth(p.points.toFloat() / p.max).fillMaxHeight().clip(CircleShape).background(c.emerald))
            }
            Text(p.detail, style = MaterialTheme.typography.bodySmall, color = c.inkMuted, modifier = Modifier.padding(top = 3.dp))
            p.tip?.let { Text("→ $it", style = MaterialTheme.typography.bodySmall, color = c.goldDeep) }
        }
    }
}

/** Thẻ gọn cho Trang chủ. */
@Composable
fun HealthChip(score: FinancialHealth.Score, onClick: () -> Unit) {
    val c = Wimm.colors
    val color = gradeColor(score)
    PremiumCard(Modifier.fillMaxWidth(), padding = 16.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                val track = c.outline
                Canvas(Modifier.size(48.dp)) {
                    val s = 5.dp.toPx()
                    drawArc(track, 0f, 360f, false, Offset(s / 2, s / 2), Size(size.width - s, size.height - s), style = Stroke(s))
                    if (score.hasData) drawArc(
                        color, -90f, 360f * score.total / 100f, false, Offset(s / 2, s / 2),
                        Size(size.width - s, size.height - s), style = Stroke(s, cap = StrokeCap.Round),
                    )
                }
                Text(if (score.hasData) "${score.total}" else "–", style = MoneyStyle.copy(fontWeight = FontWeight.Bold), color = c.ink)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t("Sức khỏe tài chính"), style = MaterialTheme.typography.titleSmall, color = c.ink)
                Text(score.grade, style = MaterialTheme.typography.bodyMedium, color = color)
            }
            Icon(Icons.Default.FavoriteBorder, null, tint = c.gold)
            Text("  ›", color = c.inkMuted)
        }
    }
}
