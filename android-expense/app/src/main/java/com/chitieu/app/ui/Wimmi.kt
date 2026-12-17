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

/** Chân dung một nhân vật (vẽ vector, không cần ảnh trong gói). [locked] = hiển thị xám. */
@Composable
fun CharacterPortrait(c: CharacterDef, size: Dp, modifier: Modifier = Modifier, locked: Boolean = false) =
    com.chitieu.app.life.Pet2DPortrait(c, size, modifier, locked = locked)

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

/** Nền phòng: cảnh hoạt hình động (mây trôi, cỏ lay, hạt bay…). [animate] = false cho ảnh thu nhỏ. */
@Composable
fun RoomBackground(id: String, modifier: Modifier = Modifier, animate: Boolean = true) =
    com.chitieu.app.life.AnimeScene(id, modifier, animate)

suspend fun Animatable<Float, *>.bounce() {
    snapTo(0.9f)
    animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
}

@Composable
fun PetAvatar(size: Dp, room: String = "room_ivory") {
    Box(Modifier.size(size).clip(CircleShape).background(Wimm.colors.emeraldSoft)) {
        RoomBackground(room, Modifier.size(size), animate = false)
        ActivePetPortrait(size)
    }
}
