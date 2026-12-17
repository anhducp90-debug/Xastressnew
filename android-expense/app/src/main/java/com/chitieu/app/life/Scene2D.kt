package com.chitieu.app.life

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Cảnh nền WIMM LIFE kiểu hoạt hình anime, vẽ hoàn toàn bằng code:
 * nhiều lớp chuyển động (parallax), ánh sáng (tia nắng, quầng sáng), hạt bay (hoa anh đào, lá,
 * đom đóm, bụi sáng) và gió dùng chung với thú cưng (cỏ, cây, đuôi, khăn cùng lay một nhịp).
 */

/** Đồng hồ hoạt cảnh dùng chung (có thể thay khi kiểm thử để xuất từng khung hình). */
object AnimClock {
    var nanos: () -> Long = { System.nanoTime() }
}

/** Gió tại thời điểm [t] (−1..1): sóng chậm + cơn gió giật. Thú cưng dùng chung để đồng bộ. */
fun sceneWind(t: Float): Float {
    val gust = sin(t * 0.23f).let { if (it > 0.6f) (it - 0.6f) * 2.5f else 0f }
    return (sin(t * 0.7f) * 0.45f + sin(t * 1.9f + 1f) * 0.2f + gust * 0.6f).coerceIn(-1f, 1f)
}

/** Số giả ngẫu nhiên ổn định theo chỉ số (0..1) — để hạt bay có vị trí cố định, không nhảy giữa các khung hình. */
internal fun rnd(i: Int, salt: Int = 0): Float {
    var x = i * 374761393 + salt * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0x7fffffff) / 2147483647f
}

/** Cảnh nền động. [animate] = false cho ảnh thu nhỏ (khung hình tĩnh). */
@Composable
fun AnimeScene(id: String, modifier: Modifier = Modifier, animate: Boolean = true) {
    var now by remember { mutableLongStateOf(AnimClock.nanos()) }
    if (animate) LaunchedEffect(Unit) { while (true) withFrameNanos { now = AnimClock.nanos() } }
    Canvas(modifier) {
        val t = if (animate) (now / 1e9f) % 10_000f else 12f
        when (id) {
            "room_garden" -> garden(t)
            "room_sunset" -> sunset(t)
            "room_night" -> night(t)
            "room_gold" -> gold(t)
            else -> cozyRoom(t)
        }
        // Bóng mềm dưới chân thú + viền tối nhẹ (vignette) như khung hình phim
        val w = size.width; val h = size.height
        drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent), Offset(w / 2, h * 0.9f), w * 0.22f),
            Offset(w * 0.28f, h * 0.86f), Size(w * 0.44f, h * 0.08f))
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.14f)), Offset(w / 2, h * 0.45f), maxOf(w, h) * 0.75f))
    }
}

// ---------------------------------------------------------------- Lớp dùng chung

private fun DrawScope.sky(top: Color, mid: Color, bottom: Color, horizon: Float) =
    drawRect(Brush.verticalGradient(0f to top, 0.6f * horizon to mid, horizon to bottom, 1f to bottom))

private fun DrawScope.glowDisc(c: Offset, r: Float, core: Color, glow: Color) {
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), glow.copy(alpha = 0.18f), Color.Transparent), c, r * 4f), r * 4f, c)
    drawCircle(core, r, c)
}

/** Mây anime: cụm hình tròn, đáy phẳng, mặt dưới tối hơn, trôi theo [speed]. */
private fun DrawScope.clouds(t: Float, n: Int, yMin: Float, yMax: Float, light: Color, shade: Color, speed: Float, scale: Float, salt: Int) {
    val w = size.width; val h = size.height
    for (i in 0 until n) {
        val cw = w * (0.22f + rnd(i, salt) * 0.2f) * scale
        val span = w + cw * 2
        val x = ((rnd(i, salt + 1) * span + t * speed * w * (0.6f + rnd(i, salt + 2) * 0.6f)) % span) - cw
        val y = h * (yMin + rnd(i, salt + 3) * (yMax - yMin))
        val k = cw / 6f
        val puffs = listOf(0f to 0f, 1.4f to -0.9f, 2.9f to -0.4f, 4.2f to 0.1f, 2.2f to 0.5f)
        puffs.forEach { (dx, dy) -> drawCircle(shade, k * 1.25f, Offset(x + dx * k, y + dy * k + k * 0.25f)) }
        puffs.forEach { (dx, dy) -> drawCircle(light, k * 1.15f, Offset(x + dx * k - k * 0.1f, y + dy * k - k * 0.05f)) }
    }
}

/** Dãy núi/đồi: [jag] = độ lởm chởm, màu nhạt dần theo khoảng cách (phối cảnh khí quyển). */
private fun DrawScope.ridge(baseY: Float, amp: Float, color: Color, seed: Int, jag: Float, drift: Float = 0f) {
    val w = size.width; val h = size.height
    val p = Path().apply {
        moveTo(0f, h)
        var x = 0f
        lineTo(0f, h * baseY)
        while (x <= w + 20f) {
            val u = (x + drift) / w
            val y = h * baseY - h * amp * (0.5f + 0.5f * sin(u * 5.3f + seed) * 0.6f + 0.4f * sin(u * 13.7f * jag + seed * 2f) * jag)
            lineTo(x, y); x += w / 40f
        }
        lineTo(w, h); close()
    }
    drawPath(p, color)
}

/** Cỏ tiền cảnh lay theo gió. */
private fun DrawScope.grass(t: Float, groundY: Float, color: Color, tip: Color, count: Int, height: Float) {
    val w = size.width; val h = size.height
    val wind = sceneWind(t)
    for (i in 0 until count) {
        val x = w * rnd(i, 31)
        val len = h * height * (0.5f + rnd(i, 32) * 0.7f)
        val sway = (wind * 0.8f + sin(t * 2.3f + i) * 0.15f) * len * 0.45f
        val base = Offset(x, h * groundY + h * 0.03f * rnd(i, 33))
        val p = Path().apply {
            moveTo(base.x - 2.2f, base.y)
            quadraticBezierTo(base.x + sway * 0.3f, base.y - len * 0.6f, base.x + sway, base.y - len)
            quadraticBezierTo(base.x + sway * 0.3f + 1.5f, base.y - len * 0.55f, base.x + 2.2f, base.y); close()
        }
        drawPath(p, if (i % 3 == 0) tip else color)
    }
}

/** Cánh hoa / lá rơi xoay tròn theo gió. */
private fun DrawScope.petals(t: Float, n: Int, colors: List<Color>, sizeK: Float, salt: Int, leaf: Boolean = false) {
    val w = size.width; val h = size.height
    val wind = sceneWind(t)
    for (i in 0 until n) {
        val fall = 0.05f + rnd(i, salt) * 0.06f
        val ph = (t * fall + rnd(i, salt + 1)) % 1f
        val x = ((rnd(i, salt + 2) * 1.3f - 0.15f + ph * (0.25f + wind * 0.25f)) % 1.2f) * w + sin(t * 1.3f + i) * w * 0.02f
        val y = ph * h * 1.1f - h * 0.05f
        val s = w * 0.012f * sizeK * (0.7f + rnd(i, salt + 3) * 0.6f)
        withTransform({ rotate(t * 90f * (0.5f + rnd(i, salt + 4)) + i * 40f, Offset(x, y)) }) {
            val p = Path().apply {
                moveTo(x, y - s); quadraticBezierTo(x + s * (if (leaf) 1.1f else 0.9f), y, x, y + s)
                quadraticBezierTo(x - s * (if (leaf) 1.1f else 0.9f), y, x, y - s); close()
            }
            // lật cánh: co theo trục x để giả 3D
            drawPath(p, colors[i % colors.size].copy(alpha = 0.55f + 0.4f * abs(sin(t * 2f + i))))
        }
    }
}

/** Hạt sáng lơ lửng (bụi trong tia nắng, đom đóm, bụi vàng). */
private fun DrawScope.motes(t: Float, n: Int, color: Color, area: Pair<Float, Float>, salt: Int, r: Float, blink: Boolean) {
    val w = size.width; val h = size.height
    for (i in 0 until n) {
        val x = w * rnd(i, salt) + sin(t * 0.4f + i * 1.7f) * w * 0.04f
        val y = h * (area.first + (area.second - area.first) * rnd(i, salt + 1)) + cos(t * 0.5f + i) * h * 0.03f - (t * 0.01f * h * rnd(i, salt + 2)) % (h * 0.1f)
        val a = if (blink) ((sin(t * (1.5f + rnd(i, salt + 3) * 2f) + i * 2f) + 1f) / 2f).let { it * it } else 0.4f + 0.4f * sin(t + i)
        val rr = w * r * (0.6f + rnd(i, salt + 4) * 0.8f)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = a * 0.9f), Color.Transparent), Offset(x, y), rr * 3f), rr * 3f, Offset(x, y))
        drawCircle(color.copy(alpha = a), rr * 0.6f, Offset(x, y))
    }
}

/** Tia nắng xiên (god rays), nhấp nháy rất nhẹ. */
private fun DrawScope.rays(t: Float, origin: Offset, color: Color, n: Int, spread: Float, length: Float) {
    for (i in 0 until n) {
        val a = (PI / 2 + (i - n / 2f) * spread).toFloat() + sin(t * 0.3f + i) * 0.02f
        val wdt = 0.05f + rnd(i, 71) * 0.06f
        val end1 = Offset(origin.x + cos(a - wdt) * length, origin.y + sin(a - wdt) * length)
        val end2 = Offset(origin.x + cos(a + wdt) * length, origin.y + sin(a + wdt) * length)
        val alpha = 0.10f + 0.06f * sin(t * 0.8f + i * 1.3f)
        drawPath(Path().apply { moveTo(origin.x, origin.y); lineTo(end1.x, end1.y); lineTo(end2.x, end2.y); close() },
            Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), origin, length))
    }
}

/** Cây kiểu anime: thân + tán nhiều lớp đung đưa theo gió. */
private fun DrawScope.tree(t: Float, x: Float, groundY: Float, hgt: Float, leaf: Color, leafDark: Color, trunk: Color, blossom: Color? = null) {
    val h = size.height
    val sway = sceneWind(t) * hgt * 0.04f
    drawPath(Path().apply {
        moveTo(x - hgt * 0.05f, h * groundY); quadraticBezierTo(x - hgt * 0.02f, h * groundY - hgt * 0.5f, x + sway * 0.5f, h * groundY - hgt * 0.62f)
        lineTo(x + hgt * 0.04f + sway * 0.5f, h * groundY - hgt * 0.6f); quadraticBezierTo(x + hgt * 0.03f, h * groundY - hgt * 0.3f, x + hgt * 0.06f, h * groundY); close()
    }, trunk)
    val c = Offset(x + sway, h * groundY - hgt * 0.78f)
    listOf(Triple(-0.22f, 0.05f, 0.26f), Triple(0.2f, 0.02f, 0.24f), Triple(0f, -0.14f, 0.28f), Triple(-0.05f, 0.12f, 0.22f)).forEach { (dx, dy, r) ->
        drawCircle(leafDark, hgt * r, Offset(c.x + dx * hgt + sway * 0.3f, c.y + dy * hgt + hgt * 0.03f))
    }
    listOf(Triple(-0.2f, 0.02f, 0.22f), Triple(0.18f, -0.01f, 0.2f), Triple(0f, -0.16f, 0.23f)).forEach { (dx, dy, r) ->
        drawCircle(leaf, hgt * r, Offset(c.x + dx * hgt + sway * 0.6f - hgt * 0.02f, c.y + dy * hgt - hgt * 0.02f))
    }
    if (blossom != null) for (i in 0 until 14) {
        drawCircle(blossom, hgt * 0.025f, Offset(c.x + (rnd(i, 91) - 0.5f) * hgt * 0.7f + sway, c.y + (rnd(i, 92) - 0.55f) * hgt * 0.5f))
    }
}

// ---------------------------------------------------------------- 5 cảnh

/** Phòng ấm áp: cửa sổ nhìn ra trời mây trôi, tia nắng chiếu vào, bụi sáng lơ lửng, chậu cây lay nhẹ. */
private fun DrawScope.cozyRoom(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFFF6EFE3), Color(0xFFEFE4D2))))
    // cửa sổ
    val win = androidx.compose.ui.geometry.Rect(w * 0.08f, h * 0.1f, w * 0.42f, h * 0.52f)
    drawRoundRect(Color(0xFFD9C7AA), Offset(win.left - w * 0.015f, win.top - w * 0.015f), Size(win.width + w * 0.03f, win.height + w * 0.03f), CornerRadius(w * 0.02f))
    drawContext.canvas.save()
    drawContext.canvas.clipRect(win.left, win.top, win.right, win.bottom)
    drawRect(Brush.verticalGradient(listOf(Color(0xFF7FB8E8), Color(0xFFCFE6F5)), win.top, win.bottom), win.topLeft, win.size)
    clouds(t, 3, 0.15f, 0.35f, Color.White, Color(0xFFDCE7F2), 0.004f, 0.6f, 5)
    ridge(0.52f, 0.06f, Color(0xFF9CC3A4), 3, 0.3f)
    drawContext.canvas.restore()
    drawLine(Color(0xFFD9C7AA), Offset(win.center.x, win.top), Offset(win.center.x, win.bottom), strokeWidth = w * 0.012f)
    drawLine(Color(0xFFD9C7AA), Offset(win.left, win.center.y), Offset(win.right, win.center.y), strokeWidth = w * 0.012f)
    // rèm
    val wind = sceneWind(t)
    drawPath(Path().apply {
        moveTo(win.right - w * 0.02f, win.top - w * 0.02f); lineTo(win.right + w * 0.06f, win.top - w * 0.02f)
        quadraticBezierTo(win.right + w * (0.05f + wind * 0.01f), win.center.y, win.right + w * (0.08f + wind * 0.015f), win.bottom + h * 0.02f)
        lineTo(win.right - w * 0.01f, win.bottom + h * 0.02f); close()
    }, Color(0xFFE8B9A5))
    // sàn gỗ
    drawRect(Brush.verticalGradient(listOf(Color(0xFFD9BE98), Color(0xFFC9A77C)), h * 0.74f, h), Offset(0f, h * 0.74f), Size(w, h * 0.26f))
    for (i in 1..4) drawLine(Color(0xFFBF9C70), Offset(0f, h * (0.74f + i * 0.055f)), Offset(w, h * (0.74f + i * 0.055f)), strokeWidth = 1.2f)
    drawRect(Color(0xFFE2D3BC), Offset(0f, h * 0.72f), Size(w, h * 0.025f))
    // chậu cây
    val px = w * 0.86f; val gy = h * 0.74f
    drawRoundRect(Color(0xFFC8775B), Offset(px - w * 0.045f, gy - h * 0.07f), Size(w * 0.09f, h * 0.07f), CornerRadius(w * 0.01f))
    for (i in 0..4) {
        val a = -PI.toFloat() / 2 + (i - 2) * 0.45f + sin(t * 1.1f + i) * 0.06f + wind * 0.05f
        val len = h * (0.13f + rnd(i, 7) * 0.06f)
        val tip = Offset(px + cos(a) * len, gy - h * 0.07f + sin(a) * len)
        drawPath(Path().apply {
            moveTo(px, gy - h * 0.07f); quadraticBezierTo(px + cos(a + 0.3f) * len * 0.6f, gy - h * 0.07f + sin(a + 0.3f) * len * 0.6f, tip.x, tip.y)
            quadraticBezierTo(px + cos(a - 0.3f) * len * 0.6f, gy - h * 0.07f + sin(a - 0.3f) * len * 0.6f, px, gy - h * 0.07f)
        }, if (i % 2 == 0) Color(0xFF5E9C6E) else Color(0xFF79B585))
    }
    // tia nắng từ cửa sổ + bụi sáng
    rays(t, Offset(win.left, win.top), Color(0xFFFFE9B8), 4, 0.09f, w * 1.1f)
    motes(t, 14, Color(0xFFFFF1C9), 0.2f to 0.75f, 11, 0.004f, blink = false)
}

/** Vườn ban ngày: trời xanh, mây lớn, núi xa trong sương, cây anh đào, cỏ lay, cánh hoa rơi, bướm bay. */
private fun DrawScope.garden(t: Float) {
    val w = size.width; val h = size.height
    sky(Color(0xFF4F9BE0), Color(0xFF9FCDF2), Color(0xFFE7F3F6), 0.62f)
    glowDisc(Offset(w * 0.82f, h * 0.14f), w * 0.05f, Color(0xFFFFFBEA), Color(0xFFFFF3C4))
    clouds(t, 4, 0.08f, 0.3f, Color.White, Color(0xFFD5E4F1), 0.006f, 1.1f, 1)
    ridge(0.58f, 0.2f, Color(0xFFA9C7DA), 1, 1f, drift = t * 2f)
    ridge(0.66f, 0.12f, Color(0xFF8DBA9F), 4, 0.5f, drift = t * 5f)
    drawRect(Brush.verticalGradient(listOf(Color(0xFF8CC77E), Color(0xFF5FA463)), h * 0.72f, h), Offset(0f, h * 0.72f), Size(w, h * 0.28f))
    ridge(0.76f, 0.05f, Color(0xFF7DBB72), 7, 0.4f)
    tree(t, w * 0.12f, 0.76f, h * 0.55f, Color(0xFFF5C1CF), Color(0xFFE8A3B6), Color(0xFF7A5646), Color.White)
    // bướm
    for (i in 0..1) {
        val bx = w * (0.65f + 0.15f * sin(t * 0.37f + i * 3f)); val by = h * (0.55f + 0.08f * sin(t * 0.83f + i * 2f))
        val flap = abs(sin(t * 12f + i))
        val col = if (i == 0) Color(0xFFF7D35B) else Color(0xFFFFFFFF)
        listOf(-1f, 1f).forEach { s -> drawOval(col, Offset(bx + (if (s < 0) -w * 0.018f * flap else 0f), by - h * 0.01f), Size(w * 0.018f * flap + 1f, h * 0.02f)) }
    }
    grass(t, 0.95f, Color(0xFF4E9356), Color(0xFF79B86A), 70, 0.08f)
    petals(t, 16, listOf(Color(0xFFF9C8D6), Color(0xFFF4AFC4), Color.White), 1f, 41)
    rays(t, Offset(w * 0.82f, h * 0.14f), Color(0xFFFFF6D8), 5, 0.14f, w * 1.2f)
}

/** Hoàng hôn: trời cam hồng, mặt trời lớn có quầng, mây sọc được chiếu sáng đáy, đàn chim, lá thu rơi. */
private fun DrawScope.sunset(t: Float) {
    val w = size.width; val h = size.height
    sky(Color(0xFF5B5A9E), Color(0xFFF29A85), Color(0xFFFBD3A0), 0.68f)
    glowDisc(Offset(w * 0.5f, h * 0.6f), w * 0.11f, Color(0xFFFFE7B0), Color(0xFFFFB27A))
    // mây sọc ngang
    for (i in 0 until 5) {
        val y = h * (0.15f + i * 0.08f); val len = w * (0.3f + rnd(i, 51) * 0.3f)
        val x = ((rnd(i, 52) * w * 1.4f + t * w * 0.01f * (1 + i % 2)) % (w * 1.4f)) - len * 0.5f
        drawRoundRect(Color(0xFFF7B5A0).copy(alpha = 0.85f), Offset(x, y), Size(len, h * 0.022f), CornerRadius(h * 0.011f))
        drawRoundRect(Color(0xFFFFD8B5).copy(alpha = 0.9f), Offset(x + len * 0.1f, y + h * 0.014f), Size(len * 0.8f, h * 0.008f), CornerRadius(h * 0.004f))
    }
    ridge(0.66f, 0.16f, Color(0xFFB0708A), 2, 0.9f)
    ridge(0.72f, 0.1f, Color(0xFF7E4F6A), 5, 0.5f)
    drawRect(Color(0xFF5C3A52), Offset(0f, h * 0.76f), Size(w, h * 0.24f))
    // đàn chim
    for (i in 0 until 5) {
        val bx = ((t * 0.03f + rnd(i, 61)) % 1.3f) * w - w * 0.15f; val by = h * (0.28f + rnd(i, 62) * 0.15f) + sin(t + i) * h * 0.01f
        val f = sin(t * 8f + i) * h * 0.012f
        drawPath(Path().apply { moveTo(bx - w * 0.02f, by - f); quadraticBezierTo(bx - w * 0.01f, by - h * 0.01f, bx, by); quadraticBezierTo(bx + w * 0.01f, by - h * 0.01f, bx + w * 0.02f, by - f) },
            Color(0xFF4A2F44), style = Stroke(w * 0.004f, cap = StrokeCap.Round))
    }
    grass(t, 0.97f, Color(0xFF4A2E44), Color(0xFF6B4560), 60, 0.07f)
    petals(t, 12, listOf(Color(0xFFE8834F), Color(0xFFF2B04E), Color(0xFFC95A3E)), 1.3f, 81, leaf = true)
    rays(t, Offset(w * 0.5f, h * 0.6f), Color(0xFFFFD2A0), 7, 0.4f, w)
}

/** Đêm: trời sao lấp lánh, sao băng, trăng có quầng, cực quang mờ, đom đóm bay quanh. */
private fun DrawScope.night(t: Float) {
    val w = size.width; val h = size.height
    sky(Color(0xFF0B1A33), Color(0xFF173A5C), Color(0xFF24506A), 0.7f)
    // cực quang
    for (k in 0..1) {
        drawPath(Path().apply {
            moveTo(0f, h * 0.25f)
            var x = 0f
            while (x <= w) { lineTo(x, h * (0.22f + k * 0.06f) + sin(x / w * 6f + t * 0.4f + k) * h * 0.05f); x += w / 30f }
            lineTo(w, h * 0.45f); lineTo(0f, h * 0.45f); close()
        }, Brush.verticalGradient(listOf(Color(0x5546E0B0), Color.Transparent), h * 0.2f, h * 0.45f))
    }
    for (i in 0 until 40) {
        val a = (sin(t * (1f + rnd(i, 21) * 3f) + i) + 1f) / 2f
        drawCircle(Color(0xFFFFF6DA).copy(alpha = 0.3f + a * 0.7f), w * 0.002f * (1f + rnd(i, 22) * 1.5f), Offset(w * rnd(i, 23), h * 0.62f * rnd(i, 24)))
    }
    // sao băng mỗi ~7 giây
    val sp = (t % 7f) / 0.9f
    if (sp < 1f) {
        val start = Offset(w * 0.2f + w * 0.6f * rnd((t / 7f).toInt(), 25), h * 0.08f)
        val head = Offset(start.x + w * 0.3f * sp, start.y + h * 0.15f * sp)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), start, head), start, head, strokeWidth = w * 0.004f, cap = StrokeCap.Round)
    }
    glowDisc(Offset(w * 0.8f, h * 0.16f), w * 0.06f, Color(0xFFF6F0DC), Color(0xFFBFD8F0))
    drawCircle(Color(0xFFE5DCC4), w * 0.012f, Offset(w * 0.785f, h * 0.15f))
    ridge(0.68f, 0.14f, Color(0xFF14324A), 3, 0.8f)
    drawRect(Color(0xFF0E2A33), Offset(0f, h * 0.74f), Size(w, h * 0.26f))
    tree(t, w * 0.88f, 0.76f, h * 0.45f, Color(0xFF1C4A45), Color(0xFF143A37), Color(0xFF0C2226))
    grass(t, 0.97f, Color(0xFF0C2A2C), Color(0xFF16403D), 60, 0.07f)
    motes(t, 12, Color(0xFFDDF59A), 0.5f to 0.92f, 13, 0.004f, blink = true)
}

/** Sảnh vàng: ánh hoàng kim, rèm, đèn lồng bay lên, bụi vàng lấp lánh. */
private fun DrawScope.gold(t: Float) {
    val w = size.width; val h = size.height
    sky(Color(0xFF7B4A2E), Color(0xFFE0A85A), Color(0xFFF7DFA8), 0.72f)
    glowDisc(Offset(w * 0.5f, h * 0.42f), w * 0.08f, Color(0xFFFFF2C8), Color(0xFFFFD27A))
    rays(t, Offset(w * 0.5f, h * 0.42f), Color(0xFFFFE7A8), 10, 0.62f, w * 0.9f)
    // cột
    listOf(0.06f, 0.94f).forEach { x ->
        drawRect(Brush.horizontalGradient(listOf(Color(0xFFC79A55), Color(0xFFF1D396), Color(0xFFB48443)), w * (x - 0.045f), w * (x + 0.045f)),
            Offset(w * (x - 0.045f), 0f), Size(w * 0.09f, h * 0.76f))
    }
    drawRect(Brush.verticalGradient(listOf(Color(0xFFE6C27E), Color(0xFFC99A55)), h * 0.74f, h), Offset(0f, h * 0.74f), Size(w, h * 0.26f))
    // đèn lồng bay lên
    for (i in 0 until 7) {
        val ph = (t * (0.03f + rnd(i, 41) * 0.02f) + rnd(i, 42)) % 1f
        val x = w * (0.12f + rnd(i, 43) * 0.76f) + sin(t * 0.6f + i) * w * 0.02f
        val y = h * (0.8f - ph * 0.9f)
        val s = w * (0.018f + rnd(i, 44) * 0.012f)
        drawCircle(Brush.radialGradient(listOf(Color(0x88FFC46A), Color.Transparent), Offset(x, y), s * 3), s * 3, Offset(x, y))
        drawRoundRect(Color(0xFFF59E4A).copy(alpha = 1f - ph * 0.5f), Offset(x - s * 0.7f, y - s), Size(s * 1.4f, s * 2f), CornerRadius(s * 0.5f))
    }
    motes(t, 16, Color(0xFFFFE7A0), 0.1f to 0.9f, 17, 0.003f, blink = true)
}
