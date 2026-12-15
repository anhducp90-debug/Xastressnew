package com.chitieu.app.ui

import android.annotation.SuppressLint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 6 biểu cảm của Wimmi (spec §9.2). Không có biểu cảm buồn/đau khổ. */
enum class Mood(val label: String) {
    HAPPY("Vui vẻ"), EXCITED("Hào hứng"), PROUD("Tự hào"),
    CURIOUS("Tò mò"), SUPPORTIVE("Đồng hành"), RELAXED("Thư thái"),
}

/**
 * Hình Wimmi. Nếu có ảnh `res/drawable-nodpi/wimmi_<mood>.png|webp` (do chủ sản phẩm cung cấp)
 * thì dùng ảnh đó; nếu không, vẽ hình tạm bằng code.
 */
@SuppressLint("DiscouragedApi")
@Composable
fun WimmiImage(mood: Mood, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val resId = remember(mood) {
        ctx.resources.getIdentifier("wimmi_${mood.name.lowercase()}", "drawable", ctx.packageName)
    }
    if (resId != 0) {
        Image(painterResource(resId), contentDescription = "Wimmi · ${mood.label}", modifier = modifier.size(size))
    } else {
        Canvas(modifier.size(size)) { drawPlaceholderWimmi(mood) }
    }
}

/** Hình tạm: một sinh vật tròn màu xanh ngọc ôm đồng xu vàng. Sẽ được thay bằng ảnh thật. */
private fun DrawScope.drawPlaceholderWimmi(mood: Mood) {
    val w = size.width
    val h = size.height
    val cx = w / 2
    // Bóng
    drawOval(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent), center = Offset(cx, h * 0.94f), radius = w * 0.36f),
        topLeft = Offset(w * 0.16f, h * 0.88f), size = Size(w * 0.68f, h * 0.1f),
    )
    // Tai
    for (sx in listOf(-1f, 1f)) {
        drawOval(
            Brush.linearGradient(listOf(Color(0xFF3E9A75), Color(0xFF1C6B50))),
            topLeft = Offset(cx + sx * w * 0.24f - w * 0.09f, h * 0.10f), size = Size(w * 0.18f, h * 0.26f),
        )
        drawOval(Color(0xFFF3D9B8), topLeft = Offset(cx + sx * w * 0.24f - w * 0.045f, h * 0.15f), size = Size(w * 0.09f, h * 0.15f))
    }
    // Thân
    drawOval(
        Brush.radialGradient(listOf(Color(0xFF4FB088), Color(0xFF237556), Color(0xFF155640)), center = Offset(cx - w * 0.1f, h * 0.38f), radius = w * 0.55f),
        topLeft = Offset(w * 0.14f, h * 0.2f), size = Size(w * 0.72f, h * 0.72f),
    )
    // Bụng
    drawOval(Color(0xFFF6EEDC), topLeft = Offset(w * 0.3f, h * 0.52f), size = Size(w * 0.4f, h * 0.34f))
    // Mắt
    val eyeY = h * 0.44f
    val ex = w * 0.13f
    val ink = Color(0xFF14231D)
    when (mood) {
        Mood.HAPPY, Mood.PROUD -> for (sx in listOf(-1f, 1f)) {
            drawArc(ink, 200f, 140f, false, topLeft = Offset(cx + sx * ex - w * 0.05f, eyeY - h * 0.03f), size = Size(w * 0.1f, h * 0.08f), style = Stroke(w * 0.022f, cap = StrokeCap.Round))
        }
        Mood.RELAXED -> for (sx in listOf(-1f, 1f)) {
            drawLine(ink, Offset(cx + sx * ex - w * 0.045f, eyeY), Offset(cx + sx * ex + w * 0.045f, eyeY), strokeWidth = w * 0.022f, cap = StrokeCap.Round)
        }
        else -> for (sx in listOf(-1f, 1f)) {
            val r = if (mood == Mood.EXCITED) w * 0.05f else w * 0.042f
            drawCircle(ink, r, Offset(cx + sx * ex, eyeY))
            drawCircle(Color.White, r * 0.35f, Offset(cx + sx * ex + r * 0.3f, eyeY - r * 0.35f))
        }
    }
    // Má hồng
    for (sx in listOf(-1f, 1f)) drawCircle(Color(0xFFE8A598).copy(alpha = 0.55f), w * 0.035f, Offset(cx + sx * w * 0.21f, h * 0.52f))
    // Miệng
    val mouth = Path()
    when (mood) {
        Mood.EXCITED -> {
            drawOval(ink, topLeft = Offset(cx - w * 0.045f, h * 0.5f), size = Size(w * 0.09f, h * 0.07f))
        }
        Mood.CURIOUS -> drawCircle(ink, w * 0.022f, Offset(cx, h * 0.53f))
        Mood.SUPPORTIVE -> {
            mouth.moveTo(cx - w * 0.05f, h * 0.515f); mouth.quadraticTo(cx, h * 0.545f, cx + w * 0.05f, h * 0.515f)
            drawPath(mouth, ink, style = Stroke(w * 0.02f, cap = StrokeCap.Round))
        }
        else -> {
            mouth.moveTo(cx - w * 0.06f, h * 0.5f); mouth.quadraticTo(cx, h * 0.57f, cx + w * 0.06f, h * 0.5f)
            drawPath(mouth, ink, style = Stroke(w * 0.022f, cap = StrokeCap.Round))
        }
    }
    // Đồng xu vàng trên tay
    val coinC = Offset(cx + w * 0.02f, h * 0.72f)
    drawCircle(Color(0xFF8E6522), w * 0.11f, coinC + Offset(0f, w * 0.012f))
    drawCircle(Brush.linearGradient(listOf(Color(0xFFF6DE97), Color(0xFFDDB45A), Color(0xFFAE8130)), start = coinC - Offset(w * 0.1f, w * 0.1f), end = coinC + Offset(w * 0.1f, w * 0.1f)), w * 0.11f, coinC)
    drawCircle(Color(0xFFAE8130).copy(alpha = 0.6f), w * 0.075f, coinC, style = Stroke(w * 0.01f))
    // Tay ôm xu
    for (sx in listOf(-1f, 1f)) drawOval(Color(0xFF237556), topLeft = Offset(coinC.x + sx * w * 0.1f - w * 0.06f, coinC.y - w * 0.05f), size = Size(w * 0.12f, w * 0.09f))
    // Ngôi sao khi tự hào
    if (mood == Mood.PROUD) {
        val star = Path()
        val c = Offset(w * 0.82f, h * 0.18f)
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) w * 0.07f else w * 0.03f
            val a = Math.toRadians((i * 36 - 90).toDouble())
            val p = Offset(c.x + (r * Math.cos(a)).toFloat(), c.y + (r * Math.sin(a)).toFloat())
            if (i == 0) star.moveTo(p.x, p.y) else star.lineTo(p.x, p.y)
        }
        star.close()
        drawPath(star, Color(0xFFDDB45A))
    }
}

// ---------------------------------------------------------------- Phòng của Wimmi (vật phẩm cửa hàng)

@Composable
fun RoomBackground(id: String, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (id) {
            "room_garden" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFDCEFE3), Color(0xFFF4F1E6))))
                drawOval(Color(0xFF9CCBAE), topLeft = Offset(-w * 0.2f, h * 0.72f), size = Size(w * 1.4f, h * 0.6f))
                for (i in 0 until 6) {
                    val x = w * (0.1f + i * 0.16f)
                    drawLine(Color(0xFF4E8F6C), Offset(x, h * 0.8f), Offset(x, h * 0.7f), strokeWidth = w * 0.008f)
                    drawCircle(if (i % 2 == 0) Color(0xFFF2C6BE) else Color(0xFFF6DE97), w * 0.022f, Offset(x, h * 0.69f))
                }
            }
            "room_sunset" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF6DCC6), Color(0xFFF7EADF), Color(0xFFF4F1E6))))
                drawCircle(Color(0xFFF2B89A).copy(alpha = 0.7f), w * 0.16f, Offset(w * 0.75f, h * 0.45f))
                drawRect(Color(0xFFE9DCCB), topLeft = Offset(0f, h * 0.78f), size = Size(w, h * 0.22f))
            }
            "room_night" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF13342A), Color(0xFF1E4B3C))))
                val stars = listOf(0.1f to 0.15f, 0.3f to 0.08f, 0.55f to 0.2f, 0.8f to 0.1f, 0.9f to 0.3f, 0.2f to 0.35f, 0.65f to 0.4f)
                stars.forEach { (x, y) -> drawCircle(Color(0xFFF6DE97), w * 0.008f, Offset(w * x, h * y)) }
                drawCircle(Color(0xFFF6EEDC), w * 0.06f, Offset(w * 0.82f, h * 0.2f))
                drawRect(Color(0xFF0E2A21), topLeft = Offset(0f, h * 0.8f), size = Size(w, h * 0.2f))
            }
            "room_gold" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF7EEDB), Color(0xFFF1E3C4))))
                for (i in 0 until 8) drawLine(Color(0xFFE5CF9E), Offset(w * i / 8f, 0f), Offset(w * i / 8f, h * 0.8f), strokeWidth = w * 0.004f)
                drawRect(Color(0xFFE2C98F), topLeft = Offset(0f, h * 0.8f), size = Size(w, h * 0.2f))
            }
            else -> { // room_ivory (mặc định, nhà khởi đầu)
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF7F5EF), Color(0xFFEFEAE0))))
                drawRoundRect(
                    Color(0xFFE3EFE8), topLeft = Offset(w * 0.08f, h * 0.12f), size = Size(w * 0.22f, h * 0.3f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.02f),
                )
                drawRect(Color(0xFFE7E0D2), topLeft = Offset(0f, h * 0.8f), size = Size(w, h * 0.2f))
            }
        }
    }
}

/** Một nhịp nảy nhẹ khi chạm vào Wimmi. */
@Composable
fun rememberBounce() = remember { Animatable(1f) }

suspend fun Animatable<Float, *>.bounce() {
    snapTo(0.9f)
    animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
}

@Composable
fun WimmiAvatar(mood: Mood, size: Dp, room: String = "room_ivory") {
    Box(Modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).background(Wimm.colors.emeraldSoft)) {
        RoomBackground(room, Modifier.size(size))
        WimmiImage(mood, size)
    }
}
