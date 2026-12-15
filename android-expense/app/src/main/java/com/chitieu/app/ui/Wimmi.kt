package com.chitieu.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.chitieu.app.life.AssetCache
import com.chitieu.app.life.Catalog
import com.chitieu.app.life.CharacterDef

/** Cảm xúc dùng cho lời khen (ánh xạ sang biểu cảm trong gói). Không có cảm xúc buồn/đau khổ. */
enum class Mood(val expression: String) {
    HAPPY("happy"), EXCITED("excited"), PROUD("proud"), CURIOUS("curious"), SUPPORTIVE("encouraging"), RELAXED("relaxed"),
}

/** Ảnh chân dung (PNG trong gói) của một nhân vật. [locked] = hiển thị xám. */
@Composable
fun CharacterPortrait(c: CharacterDef, size: Dp, modifier: Modifier = Modifier, locked: Boolean = false) {
    val ctx = LocalContext.current
    var bmp by remember(c.portrait) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(c.portrait) { bmp = AssetCache.bitmap(ctx, c.portrait) }
    val b = bmp
    if (b == null) Box(modifier.size(size)) else Image(
        b.asImageBitmap(), contentDescription = c.name.get(), modifier = modifier.size(size),
        colorFilter = if (locked) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null,
        alpha = if (locked) 0.45f else 1f,
    )
}

/** Chân dung thú đang đồng hành (dùng ở thông báo, thẻ Trang chủ…). */
@Composable
fun ActivePetPortrait(size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val cat = remember { Catalog.get(ctx) }
    val c = LifeUi.activePet ?: cat.character(cat.defaultCharacterId)
    CharacterPortrait(c, size, modifier)
}

/** Trạng thái giao diện dùng chung của WIMM LIFE. */
object LifeUi {
    var activePet by mutableStateOf<CharacterDef?>(null)
}

// ---------------------------------------------------------------- Nền phòng (vật phẩm WIMM)

@Composable
fun RoomBackground(id: String, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (id) {
            "room_garden" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFDCEFE3), Color(0xFFF4F1E6))))
                drawOval(Color(0xFFB9DCC6), topLeft = Offset(-w * 0.2f, h * 0.72f), size = Size(w * 1.4f, h * 0.6f))
            }
            "room_sunset" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF6DCC6), Color(0xFFF7EADF), Color(0xFFF4F1E6))))
                drawCircle(Color(0xFFF2B89A).copy(alpha = 0.6f), w * 0.16f, Offset(w * 0.78f, h * 0.3f))
                drawRect(Color(0xFFE9DCCB), topLeft = Offset(0f, h * 0.74f), size = Size(w, h * 0.26f))
            }
            "room_night" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF13342A), Color(0xFF1E4B3C))))
                listOf(0.1f to 0.15f, 0.3f to 0.08f, 0.55f to 0.2f, 0.8f to 0.1f, 0.9f to 0.3f, 0.2f to 0.35f)
                    .forEach { (x, y) -> drawCircle(Color(0xFFF6DE97), w * 0.008f, Offset(w * x, h * y)) }
                drawCircle(Color(0xFFF6EEDC), w * 0.05f, Offset(w * 0.84f, h * 0.16f))
                drawRect(Color(0xFF0E2A21), topLeft = Offset(0f, h * 0.74f), size = Size(w, h * 0.26f))
            }
            "room_gold" -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF7EEDB), Color(0xFFF1E3C4))))
                for (i in 0 until 8) drawLine(Color(0xFFE5CF9E), Offset(w * i / 8f, 0f), Offset(w * i / 8f, h * 0.74f), strokeWidth = w * 0.004f)
                drawRect(Color(0xFFE2C98F), topLeft = Offset(0f, h * 0.74f), size = Size(w, h * 0.26f))
            }
            else -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF7F5EF), Color(0xFFEFEAE0))))
                drawRoundRect(Color(0xFFE3EFE8), topLeft = Offset(w * 0.07f, h * 0.1f), size = Size(w * 0.2f, h * 0.28f), cornerRadius = CornerRadius(w * 0.02f))
                drawRect(Color(0xFFE7E0D2), topLeft = Offset(0f, h * 0.74f), size = Size(w, h * 0.26f))
            }
        }
        // Bóng mềm dưới chân thú
        drawOval(
            Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.14f), Color.Transparent), center = Offset(w / 2, h * 0.86f), radius = w * 0.25f),
            topLeft = Offset(w * 0.25f, h * 0.8f), size = Size(w * 0.5f, h * 0.12f),
        )
    }
}

suspend fun Animatable<Float, *>.bounce() {
    snapTo(0.9f)
    animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
}

@Composable
fun PetAvatar(size: Dp, room: String = "room_ivory") {
    Box(Modifier.size(size).clip(CircleShape).background(Wimm.colors.emeraldSoft)) {
        RoomBackground(room, Modifier.size(size))
        ActivePetPortrait(size)
    }
}
