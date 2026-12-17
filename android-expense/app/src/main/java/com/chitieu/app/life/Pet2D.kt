package com.chitieu.app.life

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * WIMM LIFE 2D — thú cưng vẽ hoàn toàn bằng vector trong code, không cần file mô hình 3D hay ảnh.
 *
 * Một bộ khung chung (đầu, thân, tay, chân, đuôi) + đặc điểm theo loài (tai, đuôi, mõm, hoa văn, sừng…)
 * + màu lấy từ palette của catalog. 6 giai đoạn tiến hoá = đổi tỉ lệ (Baby đầu to → Legend cân đối, có hào quang).
 * Biểu cảm và chuyển động (idle, wave, jump, cheer, sleep, level_up…) đều tính bằng toán.
 * ID nhân vật, vật phẩm, giai đoạn, biểu cảm và clip giữ nguyên như gói WIMM LIFE.
 */

private val OUTLINE = Color(0xFF34443D)
private val EYE = Color(0xFF2C2928)
private val BLUSH = Color(0xFFF2A7A0)

/** Hệ số tỉ lệ theo giai đoạn (đầu / thân). */
private data class StageShape(val headR: Float, val bodyW: Float, val bodyH: Float, val level: Int)

private fun stageShape(stageId: String): StageShape = when (stageId) {
    "baby" -> StageShape(25f, 30f, 25f, 0)
    "young" -> StageShape(24f, 32f, 29f, 1)
    "explorer" -> StageShape(23f, 33f, 32f, 2)
    "adventurer" -> StageShape(22.5f, 34f, 34f, 3)
    "master" -> StageShape(22f, 35f, 35f, 4)
    else -> StageShape(22f, 36f, 36f, 5) // legend
}

private fun hex(s: String?, fallback: Color): Color = runCatching {
    val v = s!!.removePrefix("#").toLong(16)
    Color(0xFF000000 or v)
}.getOrDefault(fallback)

private fun Color.shade(f: Float) = Color(red * f, green * f, blue * f, alpha)
private fun Color.mix(o: Color, t: Float) = Color(red + (o.red - red) * t, green + (o.green - green) * t, blue + (o.blue - blue) * t, alpha)

/** Màu của nhân vật (từ catalog: primary/secondary/accent). */
data class PetPalette(val primary: Color, val secondary: Color, val accent: Color) {
    val dark get() = primary.shade(0.78f)
}

fun paletteOf(c: CharacterDef) = PetPalette(
    Color(0xFF000000 or (c.primaryColor and 0xFFFFFF)),
    c.secondaryHex?.let { hex(it, Color(0xFFF4EBDD)) } ?: Color(0xFFF4EBDD),
    Color(0xFF000000 or (c.accentColor and 0xFFFFFF)),
)

/** Tư thế ở một thời điểm (tính từ clip + thời gian). */
private class Pose {
    var lift = 0f        // nhảy lên (đơn vị)
    var squash = 1f      // nén theo chiều dọc
    var tilt = 0f        // nghiêng cả người (độ)
    var headTilt = 0f
    var armL = 0f        // góc tay (độ, âm = giơ lên)
    var armR = 0f
    var tail = 0f
    var earDroop = 0f
    var eyesClosed = false
    var blink = false
    var lookX = 0f
    var sparkle = 0f     // 0..1 hiệu ứng lấp lánh
    var glow = 0f
    var hearts = 0f
    var zzz = false
    var confetti = 0f
    var lookY = 0f
    var lid = 0f         // mí mắt khép 0..1 (chớp mắt mượt)
    var earFlick = 0f    // giật tai (độ)
    var yawn = 0f        // 0..1 ngáp
    var wind = 0f
    var tap = 0f         // 1 → 0 sau khi được chạm
    var emote = ""       // biểu tượng manga tạm thời ("!", "?", "note")
}

private fun pose(clip: String, t: Float, time: Float, gaze: Offset? = null, sinceTap: Float = 99f): Pose = Pose().apply {
    // Thở + chớp mắt mượt (thỉnh thoảng chớp đôi) + đuôi lay theo gió
    wind = sceneWind(time)
    squash = 1f + sin(time * 2.2f) * 0.018f
    tail = sin(time * 2.6f) * 10f + wind * 9f
    val bp = time % 3.9f
    fun lidAt(x: Float) = if (x in 0f..0.18f) sin(PI.toFloat() * x / 0.18f) else 0f
    lid = max(lidAt(bp), if (((time / 3.9f).toInt() % 3) == 1) lidAt(bp - 0.28f) else 0f)
    blink = lid > 0.85f
    lookX = sin(time * 0.45f) * 0.6f
    if (gaze != null && sinceTap < 2.5f) { lookX = gaze.x * 1.6f; lookY = gaze.y * 1.2f }
    if (sinceTap < 0.9f) {
        // được chạm: bật nhảy + nhún (squash & stretch)
        val q = sinceTap / 0.9f
        tap = 1f - q
        lift = sin(PI.toFloat() * q) * 9f
        squash = if (q < 0.1f) 0.88f else if (q > 0.92f) 0.93f else 1.05f
    }
    fun ease(x: Float) = (1 - cos(PI * x.coerceIn(0f, 1f))).toFloat() / 2
    when (clip) {
        "walk", "run" -> { lift = abs(sin(time * if (clip == "run") 12f else 7f)) * 3f; tilt = sin(time * 7f) * 3f; tail = sin(time * 7f) * 18f }
        "jump", "play" -> {
            val p = (t / 0.9f).coerceIn(0f, 1f)
            lift = sin(PI.toFloat() * p) * 16f
            squash = if (p < 0.12f || p > 0.9f) 0.9f else 1.04f
            armL = -50f * sin(PI.toFloat() * p); armR = armL
            if (clip == "play") tilt = sin(p * 4 * PI.toFloat()) * 8f
        }
        "wave" -> { armR = -110f + sin(t * 14f) * 22f; headTilt = 6f; tail = sin(time * 5f) * 18f }
        "cheer", "celebrate", "level_up" -> {
            val p = (t / 1.3f).coerceIn(0f, 1f)
            lift = abs(sin(PI.toFloat() * 2 * p)) * 10f * (1 - p * 0.5f)
            armL = -130f + sin(t * 12f) * 15f; armR = -130f - sin(t * 12f) * 15f
            sparkle = 1f - p * 0.3f
            if (clip == "celebrate") confetti = 1f
            if (clip == "level_up") glow = 1f - ease(p) * 0.4f
            tail = sin(time * 8f) * 22f
        }
        "rest" -> { squash = 0.97f + sin(time * 1.6f) * 0.015f; eyesClosed = false; headTilt = -4f }
        "sleep" -> { squash = 0.94f + sin(time * 1.3f) * 0.02f; eyesClosed = true; headTilt = -8f; zzz = true; tail = sin(time) * 4f; earDroop = 10f }
        "sad_soft" -> { headTilt = -6f; earDroop = 18f; tail = sin(time) * 3f }
        else -> {
            headTilt = sin(time * 0.8f) * 2.5f
            // Tự làm việc riêng khi rảnh: mỗi ~5,5 giây chọn một hành động
            val slot = (time / 5.5f).toInt()
            val u = time % 5.5f
            when ((rnd(slot, 7) * 6).toInt()) {
                0 -> if (u < 2.4f) { lookX = sin(u * 2.6f) * 2f; headTilt = sin(u * 2.6f) * 8f }           // nhìn quanh
                1 -> if (u < 0.6f) earFlick = sin(u * 30f) * 14f * (1 - u / 0.6f)                        // giật tai
                2 -> if (u < 0.7f) { lift = sin(PI.toFloat() * u / 0.7f) * 5f; squash = if (u < 0.08f) 0.92f else 1.03f } // nhảy nhẹ
                3 -> if (u < 1.6f) {                                                                        // ngáp + vươn vai
                    val k = sin(PI.toFloat() * u / 1.6f)
                    yawn = k; armL = -70f * k; armR = -70f * k; squash = 1f + 0.05f * k; lid = max(lid, k)
                }
                4 -> if (u < 2f) tilt = sin(u * 6f) * 6f * (1 - u / 2f)                                   // lắc lư
                else -> if (u < 1.2f) emote = "note"                                                      // ngân nga
            }
        }
    }
    if (gaze != null && sinceTap < 1.2f) emote = "!"
}

/** Biểu cảm mặc định theo clip khi màn hình không chỉ định. */
private fun expressionFor(clip: String) = when (clip) {
    "wave" -> "happy"; "jump", "play" -> "excited"; "cheer", "celebrate", "level_up" -> "excited"
    "sleep" -> "sleepy"; "rest" -> "relaxed"; "sad_soft" -> "encouraging"; else -> "neutral"
}

/**
 * Thú cưng 2D động — thay cho Pet3D, cùng tham số.
 * [expression]: một trong các biểu cảm của catalog (happy, excited, proud, curious, surprised, thinking,
 * encouraging, relaxed, sleepy, affectionate); null = theo clip đang chạy.
 */
@Composable
fun Pet2D(
    character: CharacterDef,
    stageId: String,
    equipped: List<String>,
    modifier: Modifier = Modifier,
    controller: PetController = remember { PetController() },
    furniture: List<String> = emptyList(),
    expression: String? = null,
    fixedFrame: Boolean = true,
    animate: Boolean = true,
    onTap: (() -> Unit)? = null,
) {
    var now by remember { mutableLongStateOf(AnimClock.nanos()) }
    if (animate) LaunchedEffect(Unit) { while (true) withFrameNanos { now = AnimClock.nanos() } }
    val stage = character.stages.firstOrNull { it.id == stageId } ?: character.stages.first()
    val palette = remember(character.id) { paletteOf(character) }
    // Chạm: mắt nhìn theo chỗ chạm, thú nhún nhảy
    var tapAt by remember { mutableLongStateOf(0L) }
    var gaze by remember { mutableStateOf<Offset?>(null) }
    Canvas(modifier.then(if (animate) Modifier.pointerInput(onTap) {
        detectTapGestures { pos ->
            gaze = Offset(((pos.x / size.width) - 0.5f) * 2f, ((pos.y / size.height) - 0.45f) * 2f)
            tapAt = AnimClock.nanos()
            onTap?.invoke()
        }
    } else Modifier)) {
        val time = if (animate) (now / 1e9f) % 1000f else 0.5f
        var clip = controller.clipId
        var t = ((now - controller.startedAt).coerceAtLeast(0)) / 1e9f
        val oneShot = clip !in setOf("idle", "walk", "run", "rest", "sleep")
        if (oneShot && t > 1.6f) { clip = controller.restClip; t = time }
        if (!animate) { clip = "idle"; t = 0f }
        val sinceTap = if (tapAt == 0L) 99f else ((now - tapAt) / 1e9f).let { if (it < 0f) 99f else it }
        val p = pose(clip, t, time, gaze, sinceTap)
        if (!animate) { p.blink = false; p.lid = 0f }
        // Biểu cảm do màn hình chỉ định giữ ~4 giây sau mỗi tương tác rồi trở về mặc định (mắt mở)
        val sinceAction = min((now - controller.startedAt) / 1e9f, sinceTap)
        val expr = when {
            clip == "sleep" -> "sleepy"
            expression != null && (sinceAction < 4f || !animate) -> expression
            else -> expressionFor(clip)
        }
        drawFurniture(furniture)
        // Khung cố định cao ~118 đơn vị: Baby nhỏ, Legend lớn (scale từ catalog)
        val unit = min(size.width / 100f, size.height / 122f)
        val s = if (fixedFrame) stage.scale else 1f
        translate(size.width / 2, size.height * 0.9f) {
            scale(unit * s, unit * s, pivot = Offset.Zero) {
                drawPet(character.species, stageShape(stage.id), palette, p, expr, equipped, time)
            }
        }
    }
}

/** Chân dung tĩnh (danh sách, thẻ Trang chủ, thông báo). */
@Composable
fun Pet2DPortrait(character: CharacterDef, size: Dp, modifier: Modifier = Modifier, stageId: String = "young", locked: Boolean = false) {
    val palette = remember(character.id, locked) {
        paletteOf(character).let { if (!locked) it else PetPalette(gray(it.primary), gray(it.secondary), gray(it.accent)) }
    }
    Canvas(modifier.size(size)) {
        val unit = min(this.size.width / 86f, this.size.height / 86f)
        translate(this.size.width / 2, this.size.height * 0.97f) {
            scale(unit, unit, pivot = Offset.Zero) {
                drawPet(character.species, stageShape(stageId), palette, Pose(), if (locked) "relaxed" else "happy",
                    if (locked) emptyList() else character.defaultEquipment, 0.5f)
            }
        }
    }
}

private fun gray(c: Color): Color { val l = c.red * 0.3f + c.green * 0.59f + c.blue * 0.11f; return Color(l, l, l).mix(Color.White, 0.35f) }

// =====================================================================================================
// Vẽ thú. Toạ độ đơn vị: gốc (0,0) = mặt đất giữa hai chân, y âm là lên trên.

private fun DrawScope.blob(path: Path, fill: Color, stroke: Float = 1.6f, outline: Color = OUTLINE) {
    drawPath(path, fill)
    drawPath(path, outline.copy(alpha = 0.85f), style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.oval(cx: Float, cy: Float, rx: Float, ry: Float, fill: Color, stroke: Float = 1.6f, outline: Boolean = true) {
    val r = Rect(cx - rx, cy - ry, cx + rx, cy + ry)
    drawOval(fill, r.topLeft, r.size)
    if (outline) drawOval(OUTLINE.copy(alpha = 0.85f), r.topLeft, r.size, style = Stroke(stroke))
}

private fun ovalPath(cx: Float, cy: Float, rx: Float, ry: Float) = Path().apply { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }

/**
 * Đổ bóng kiểu anime (cel shading): một mảng tối hình lưỡi liềm phía dưới-phải, cạnh rõ,
 * và vệt sáng viền phía trên-trái. Ánh sáng chiếu từ trên-trái.
 */
private fun DrawScope.celShade(cx: Float, cy: Float, rx: Float, ry: Float, base: Color) {
    val shape = ovalPath(cx, cy, rx, ry)
    val lit = ovalPath(cx - rx * 0.16f, cy - ry * 0.2f, rx * 1.02f, ry * 1.0f)
    val shadow = Path().apply { op(shape, lit, PathOperation.Difference) }
    drawPath(shadow, base.shade(0.8f).copy(alpha = 0.55f))
    val rim = Path().apply { op(shape, ovalPath(cx + rx * 0.08f, cy + ry * 0.1f, rx, ry), PathOperation.Difference) }
    drawPath(rim, Color.White.copy(alpha = 0.22f))
}

/** Chỏm tóc "ahoge" trên đỉnh đầu, lay theo gió. */
private fun DrawScope.ahoge(g: Geo, color: Color, wind: Float, time: Float) {
    val top = g.headCy - g.hr * 0.97f
    val sway = wind * 3f + sin(time * 3f) * 0.8f
    val path = Path().apply {
        moveTo(-1.6f, top + 2f)
        cubicTo(-2f + sway * 0.3f, top - 6f, 4f + sway, top - 9f, 6f + sway * 1.2f, top - 5f)
        cubicTo(3f + sway, top - 6f, 0.5f + sway * 0.3f, top - 3f, 1.6f, top + 2f); close()
    }
    blob(path, color, 1.1f)
}

private class Geo(val st: StageShape, p: Pose) {
    val bodyCy = -(st.bodyH / 2 + 3f) - p.lift
    val bodyTop = bodyCy - st.bodyH / 2
    val headCx = 0f
    val headCy = bodyTop - st.headR * 0.62f
    val hr = st.headR
}

private fun DrawScope.drawPet(species: String, st: StageShape, pal: PetPalette, p: Pose, expr: String, equipped: List<String>, time: Float) {
    val g = Geo(st, p)
    // Bóng dưới chân (nhỏ lại khi nhảy)
    val shadowK = 1f - (p.lift / 30f).coerceIn(0f, 0.5f)
    drawOval(Color.Black.copy(alpha = 0.10f), Offset(-st.bodyW * 0.6f * shadowK, -2.5f), Size(st.bodyW * 1.2f * shadowK, 5f))

    if (p.glow > 0 || st.level >= 5) {
        val a = max(p.glow, if (st.level >= 5) 0.55f + sin(time * 2f) * 0.1f else 0f)
        drawCircle(Brush.radialGradient(listOf(pal.accent.copy(alpha = 0.45f * a), Color.Transparent), Offset(0f, g.bodyCy - 10f), 70f), 70f, Offset(0f, g.bodyCy - 10f))
    }

    withTransform({
        rotate(p.tilt, Offset(0f, 0f))
        scale(1f, p.squash, Offset(0f, 0f))
    }) {
        // Sau lưng: cánh, ba lô
        if ("wings_dream" in equipped) drawWings(g, time)
        if (species == "owl") drawOwlWingsBack(g, pal)
        if ("backpack_mini" in equipped) drawBackpack(g)
        drawTail(species, g, pal, p)
        // Chân
        val footY = -2.5f - p.lift
        listOf(-1f, 1f).forEach { side ->
            oval(side * st.bodyW * 0.26f, footY, 7f, 4.2f, if (species == "panda") OUTLINE.mix(pal.primary, 0.4f) else if (species == "chick") pal.accent.mix(Color(0xFFE8A13A), 0.6f) else pal.dark)
        }
        // Thân
        val bodyColor = if (species == "panda") pal.secondary else pal.primary
        blob(ovalPath(0f, g.bodyCy, st.bodyW / 2, st.bodyH / 2), bodyColor)
        celShade(0f, g.bodyCy, st.bodyW / 2, st.bodyH / 2, bodyColor)
        if (species != "panda" && species != "owl") oval(0f, g.bodyCy + st.bodyH * 0.1f, st.bodyW * 0.3f, st.bodyH * 0.32f, pal.secondary, outline = false)
        if (species == "owl") drawOwlChest(g, pal)
        if (species == "deer") listOf(-0.25f to -0.1f, 0.28f to -0.2f, 0.12f to 0.15f).forEach { (x, y) ->
            drawCircle(pal.secondary.copy(alpha = 0.9f), 1.8f, Offset(st.bodyW * x, g.bodyCy + st.bodyH * y))
        }
        if (species == "hedgehog") drawSpikes(g, pal, back = true)
        // Tay
        val armColor = if (species == "panda") OUTLINE.mix(pal.primary, 0.4f) else pal.primary
        drawArm(g, -1f, p.armL, armColor, species)
        drawArm(g, 1f, p.armR, armColor, species)
        // Đầu
        withTransform({ rotate(p.headTilt, Offset(g.headCx, g.headCy + g.hr * 0.8f)) }) {
            drawEarsBack(species, g, pal, p)
            val headColor = if (species == "panda") pal.secondary else pal.primary
            blob(ovalPath(g.headCx, g.headCy, g.hr * 1.1f, g.hr), headColor)
            celShade(g.headCx, g.headCy, g.hr * 1.1f, g.hr, headColor)
            // ánh sáng mềm
            drawOval(Color.White.copy(alpha = 0.16f), Offset(g.headCx - g.hr * 0.75f, g.headCy - g.hr * 0.85f), Size(g.hr * 0.9f, g.hr * 0.55f))
            if (species !in setOf("chick", "hedgehog", "unicorn", "deer") && equipped.none { it.startsWith("hat_") || it == "crown_legend" })
                ahoge(g, if (species == "panda") OUTLINE.mix(pal.primary, 0.4f) else pal.primary, p.wind, time)
            drawFaceMarks(species, g, pal)
            drawEarsFront(species, g, pal, p)
            drawFace(species, g, pal, p, expr, time)
            drawHeadExtras(species, g, pal, st)
            // Đồ đội đầu
            if ("glasses_round" in equipped) drawGlasses(g)
            if ("hat_scholar" in equipped) drawScholarHat(g)
            if ("hat_explorer" in equipped) drawExplorerHat(g)
            if ("bow_garden" in equipped) drawBow(g)
            if ("crown_legend" in equipped) drawCrown(g, time)
        }
        // Khăn quàng: vẽ sau đầu, ngay dưới cằm
        if ("outfit_signature_scarf" in equipped) drawScarf(g, Color(0xFFE0B354), Color(0xFF1F7A57), stripes = false, wind = p.wind)
        if ("scarf_winter" in equipped) drawScarf(g, Color(0xFFC85A4E), Color.White, stripes = true, wind = p.wind)
        if (st.level >= 4) drawEmblem(g, pal, st)
    }
    if (p.sparkle > 0 || st.level >= 5) drawSparkles(g, pal, time, if (p.sparkle > 0) p.sparkle else 0.5f)
    if (p.zzz) drawZzz(g, time)
    if (p.confetti > 0) drawConfetti(time)
    if (expr == "affectionate" || p.tap > 0.3f) drawHearts(g, time)
    drawEmote(g, p.emote, expr, time, p)
}

private fun DrawScope.drawArm(g: Geo, side: Float, angle: Float, color: Color, species: String) {
    val sx = side * g.st.bodyW * 0.42f
    val sy = g.bodyCy - g.st.bodyH * 0.12f
    withTransform({ rotate(side * -angle, Offset(sx, sy - 3f)) }) {
        if (species == "chick" || species == "owl") {
            val path = Path().apply {
                moveTo(sx, sy - 5f); quadraticBezierTo(sx + side * 9f, sy, sx + side * 3f, sy + 9f); quadraticBezierTo(sx - side * 1f, sy + 3f, sx, sy - 5f); close()
            }
            blob(path, color.shade(0.9f))
        } else oval(sx + side * 1.5f, sy + 3f, 4.6f, 7.5f, color.shade(0.92f))
    }
}

private fun DrawScope.drawTail(species: String, g: Geo, pal: PetPalette, p: Pose) {
    val bx = g.st.bodyW * 0.42f
    val by = g.bodyCy + g.st.bodyH * 0.2f
    withTransform({ rotate(p.tail, Offset(bx, by)) }) {
        when (species) {
            "fox", "red_panda" -> {
                val path = Path().apply {
                    moveTo(bx - 2f, by + 4f)
                    cubicTo(bx + 18f, by + 6f, bx + 24f, by - 14f, bx + 14f, by - 26f)
                    cubicTo(bx + 8f, by - 16f, bx + 4f, by - 6f, bx - 3f, by - 4f); close()
                }
                blob(path, pal.primary)
                if (species == "fox") blob(Path().apply {
                    moveTo(bx + 11.5f, by - 20f); quadraticBezierTo(bx + 18f, by - 22f, bx + 14f, by - 26f); quadraticBezierTo(bx + 10f, by - 23f, bx + 11.5f, by - 20f); close()
                }, pal.secondary, 1.2f)
                else listOf(0.3f, 0.55f, 0.78f).forEach { k ->
                    drawLine(pal.dark.shade(0.75f), Offset(bx + 6f + 12f * k, by - 2f - 18f * k), Offset(bx + 12f + 8f * k, by + 2f - 18f * k), strokeWidth = 2.4f, cap = StrokeCap.Round)
                }
            }
            "cat" -> drawPath(Path().apply { moveTo(bx - 2f, by); cubicTo(bx + 16f, by + 2f, bx + 8f, by - 22f, bx + 18f, by - 26f) },
                pal.primary, style = Stroke(5f, cap = StrokeCap.Round)).also {
                drawPath(Path().apply { moveTo(bx - 2f, by); cubicTo(bx + 16f, by + 2f, bx + 8f, by - 22f, bx + 18f, by - 26f) },
                    OUTLINE.copy(alpha = 0.25f), style = Stroke(6.6f, cap = StrokeCap.Round))
                drawPath(Path().apply { moveTo(bx - 2f, by); cubicTo(bx + 16f, by + 2f, bx + 8f, by - 22f, bx + 18f, by - 26f) },
                    pal.primary, style = Stroke(4.6f, cap = StrokeCap.Round))
            }
            "rabbit" -> oval(bx + 2f, by + 2f, 5f, 5f, pal.secondary)
            "dog" -> blob(Path().apply { moveTo(bx - 2f, by - 2f); quadraticBezierTo(bx + 12f, by - 6f, bx + 10f, by - 16f); quadraticBezierTo(bx + 6f, by - 6f, bx - 2f, by + 3f); close() }, pal.primary)
            "otter" -> blob(Path().apply { moveTo(bx - 2f, by + 4f); quadraticBezierTo(bx + 20f, by + 6f, bx + 22f, by - 2f); quadraticBezierTo(bx + 10f, by - 2f, bx - 3f, by - 3f); close() }, pal.dark)
            "deer", "panda", "hedgehog" -> oval(bx + 1f, by - 2f, 3.6f, 3.2f, if (species == "panda") OUTLINE.mix(pal.primary, 0.4f) else pal.secondary)
            "unicorn" -> {
                val path = Path().apply {
                    moveTo(bx - 2f, by - 2f); cubicTo(bx + 14f, by - 10f, bx + 20f, by + 6f, bx + 12f, by + 14f)
                    cubicTo(bx + 10f, by + 4f, bx + 6f, by + 2f, bx - 2f, by + 4f); close()
                }
                blob(path, pal.accent.mix(pal.primary, 0.35f))
            }
            "chick" -> blob(Path().apply { moveTo(bx - 3f, by - 4f); lineTo(bx + 7f, by - 10f); lineTo(bx + 4f, by - 2f); lineTo(bx + 8f, by + 1f); lineTo(bx - 3f, by + 2f); close() }, pal.primary)
            "owl" -> blob(Path().apply { moveTo(bx - 4f, by + 2f); lineTo(bx + 5f, by + 10f); lineTo(bx + 1f, by + 10f); lineTo(bx - 6f, by + 6f); close() }, pal.dark)
        }
    }
}

private fun earPath(cx: Float, cy: Float, w: Float, h: Float, lean: Float): Path = Path().apply {
    moveTo(cx - w / 2, cy); quadraticBezierTo(cx - w * 0.2f + lean * 0.4f, cy - h * 0.8f, cx + lean, cy - h)
    quadraticBezierTo(cx + w * 0.3f + lean * 0.6f, cy - h * 0.6f, cx + w / 2, cy); close()
}

private fun DrawScope.drawEarsBack(species: String, g: Geo, pal: PetPalette, p: Pose) {
    val r = g.hr
    val top = g.headCy - r * 0.62f
    fun pair(block: (side: Float) -> Unit) { block(-1f); block(1f) }
    when (species) {
        "fox", "cat" -> pair { s ->
            val h = if (species == "fox") r * 0.95f else r * 0.72f
            withTransform({ rotate(s * (p.earDroop + 4f) + (if (s > 0) p.earFlick else 0f), Offset(s * r * 0.55f, top + 6f)) }) {
                blob(earPath(s * r * 0.58f, top + 6f, r * 0.62f, h, s * r * 0.12f), pal.primary)
                drawPath(earPath(s * r * 0.58f, top + 5f, r * 0.32f, h * 0.68f, s * r * 0.08f), pal.secondary.mix(BLUSH, 0.25f))
            }
        }
        "rabbit" -> pair { s ->
            withTransform({ rotate(s * (8f + p.earDroop * 2f) + (if (s > 0) p.earFlick else 0f) + p.wind * 4f, Offset(s * r * 0.3f, top + 4f)) }) {
                blob(ovalPath(s * r * 0.32f, top - r * 0.62f, r * 0.24f, r * 0.82f), pal.primary)
                drawOval(pal.secondary.mix(BLUSH, 0.35f), Offset(s * r * 0.32f - r * 0.11f, top - r * 1.2f), Size(r * 0.22f, r * 1.1f))
            }
        }
        "deer" -> pair { s ->
            // gạc
            val bx = s * r * 0.35f
            val path = Path().apply {
                moveTo(bx, top + 2f); lineTo(bx + s * 3f, top - r * 0.55f); lineTo(bx + s * 9f, top - r * 0.85f)
                moveTo(bx + s * 3f, top - r * 0.55f); lineTo(bx - s * 2f, top - r * 0.9f)
                moveTo(bx + s * 1.5f, top - r * 0.25f); lineTo(bx + s * 8f, top - r * 0.35f)
            }
            drawPath(path, OUTLINE.copy(alpha = 0.85f), style = Stroke(4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, pal.accent.mix(Color(0xFFE6D3B3), 0.5f), style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            withTransform({ rotate(s * (60f + p.earDroop), Offset(s * r * 0.8f, top + 8f)) }) {
                blob(ovalPath(s * r * 0.8f, top + 2f, r * 0.17f, r * 0.34f), pal.primary)
            }
        }
        "panda", "red_panda", "otter", "hedgehog" -> pair { s ->
            val er = when (species) { "otter" -> r * 0.18f; "hedgehog" -> r * 0.17f; else -> r * 0.28f }
            val c = if (species == "panda") OUTLINE.mix(pal.primary, 0.4f) else pal.primary
            oval(s * r * 0.72f, top + 4f, er, er, c)
            if (species == "red_panda") drawCircle(pal.secondary, er * 0.55f, Offset(s * r * 0.72f, top + 4.5f))
        }
        "owl" -> pair { s -> blob(earPath(s * r * 0.7f, top + 6f, r * 0.42f, r * 0.5f, s * r * 0.18f), pal.dark) }
        "unicorn" -> pair { s -> blob(earPath(s * r * 0.6f, top + 6f, r * 0.4f, r * 0.55f, s * r * 0.1f), pal.primary) }
        "chick" -> {
            // chỏm lông
            val path = Path().apply {
                moveTo(-2f, top + 2f); quadraticBezierTo(-6f, top - 8f, -1f, top - 10f); quadraticBezierTo(0f, top - 4f, 2f, top - 9f)
                quadraticBezierTo(6f, top - 6f, 3f, top + 2f); close()
            }
            blob(path, pal.primary)
        }
    }
}

private fun DrawScope.drawEarsFront(species: String, g: Geo, pal: PetPalette, p: Pose) {
    if (species != "dog") return
    val r = g.hr
    listOf(-1f, 1f).forEach { s ->
        withTransform({ rotate(s * (-8f + p.earDroop * 0.5f), Offset(s * r * 0.9f, g.headCy - r * 0.5f)) }) {
            blob(ovalPath(s * r * 0.98f, g.headCy - r * 0.05f, r * 0.26f, r * 0.55f), pal.dark)
        }
    }
}

private fun DrawScope.drawFaceMarks(species: String, g: Geo, pal: PetPalette) {
    val r = g.hr
    val cy = g.headCy
    when (species) {
        "fox", "red_panda" -> {
            // mặt nạ trắng hai bên má
            listOf(-1f, 1f).forEach { s ->
                drawPath(Path().apply {
                    moveTo(s * r * 0.08f, cy + r * 0.15f); quadraticBezierTo(s * r * 0.55f, cy - r * 0.05f, s * r * 1.02f, cy + r * 0.3f)
                    quadraticBezierTo(s * r * 0.6f, cy + r * 0.95f, s * r * 0.05f, cy + r * 0.82f); close()
                }, pal.secondary)
            }
        }
        "panda" -> listOf(-1f, 1f).forEach { s ->
            withTransform({ rotate(s * 25f, Offset(s * r * 0.38f, cy + r * 0.1f)) }) {
                drawOval(OUTLINE.mix(pal.primary, 0.4f), Offset(s * r * 0.38f - r * 0.2f, cy + r * 0.1f - r * 0.26f), Size(r * 0.4f, r * 0.52f))
            }
        }
        "otter", "dog", "deer", "cat", "unicorn", "rabbit" -> oval(0f, cy + r * 0.48f, r * (if (species == "cat") 0.36f else 0.46f), r * 0.32f, pal.secondary, outline = false)
        "owl" -> listOf(-1f, 1f).forEach { s -> drawCircle(pal.secondary, r * 0.36f, Offset(s * r * 0.4f, cy + r * 0.12f)) }
        "hedgehog" -> {
            drawSpikes(g, pal, back = false)
            oval(0f, cy + r * 0.3f, r * 0.8f, r * 0.62f, pal.secondary, outline = false)
        }
    }
}

private fun DrawScope.drawSpikes(g: Geo, pal: PetPalette, back: Boolean) {
    val r = g.hr
    val col = pal.dark.shade(0.85f)
    if (back) {
        val cy = g.bodyCy
        val w = g.st.bodyW / 2
        for (i in 0..6) {
            val a = PI.toFloat() * (1.05f + i * 0.15f)
            val x = cos(a) * w; val y = sin(a) * g.st.bodyH / 2 + cy
            blob(Path().apply { moveTo(x - 3f, y + 2f); lineTo(x * 1.25f, y - 5f); lineTo(x + 3f, y + 2f); close() }, col, 1.2f)
        }
    } else {
        for (i in 0..8) {
            val a = PI.toFloat() * (1.0f + i * 0.125f)
            val x = cos(a) * r * 1.05f; val y = sin(a) * r * 0.95f + g.headCy
            blob(Path().apply { moveTo(x - 3.5f, y + 3f); lineTo(x * 1.28f, y - 6.5f + (g.headCy - y) * 0.15f); lineTo(x + 3.5f, y + 3f); close() }, col, 1.2f)
        }
    }
}

private fun DrawScope.drawFace(species: String, g: Geo, pal: PetPalette, p: Pose, expr: String, time: Float) {
    val r = g.hr
    val ey = g.headCy + r * 0.1f
    val ex = r * 0.4f
    val er = r * 0.14f
    val closed = p.eyesClosed || expr == "sleepy"
    val eyeStroke = Stroke(r * 0.085f, cap = StrokeCap.Round)
    listOf(-1f, 1f).forEach { s ->
        val cx = s * ex + p.lookX
        when {
            closed || expr == "relaxed" && p.blink -> drawLine(EYE, Offset(cx - er, ey + er * 0.3f), Offset(cx + er, ey + er * 0.3f), strokeWidth = r * 0.08f, cap = StrokeCap.Round)
            expr == "happy" || expr == "affectionate" || (expr == "encouraging" && s > 0) ->
                drawArc(EYE, 200f, 140f, false, Offset(cx - er, ey - er * 0.4f), Size(er * 2, er * 2), style = eyeStroke)
            expr == "proud" -> drawArc(EYE, 20f, 140f, false, Offset(cx - er, ey - er * 1.3f), Size(er * 2, er * 1.6f), style = eyeStroke)
            expr == "relaxed" -> {
                drawOval(EYE, Offset(cx - er * 0.9f, ey - er * 0.35f), Size(er * 1.8f, er * 1.1f))
                drawLine(if (species == "panda") OUTLINE.mix(pal.primary, 0.4f) else pal.primary, Offset(cx - er * 1.1f, ey - er * 0.35f), Offset(cx + er * 1.1f, ey - er * 0.35f), strokeWidth = er * 0.7f)
            }
            p.blink -> drawLine(EYE, Offset(cx - er, ey), Offset(cx + er, ey), strokeWidth = r * 0.08f, cap = StrokeCap.Round)
            else -> animeEye(cx, ey + p.lookY * 0.6f, er, s, pal, expr, p.lid, time)
        }
        // má hồng (+ vạch chéo kiểu anime khi xúc động / vừa được chạm)
        val shy = expr == "affectionate" || expr == "excited" || p.tap > 0f
        drawOval(BLUSH.copy(alpha = if (shy) 0.6f else 0.32f), Offset(s * r * 0.68f - r * 0.15f, ey + r * 0.28f), Size(r * 0.3f, r * 0.16f))
        if (shy) for (i in 0..2) {
            val x = s * r * 0.68f - r * 0.1f + i * r * 0.08f
            drawLine(Color(0xFFD9666E).copy(alpha = 0.7f), Offset(x + r * 0.03f, ey + r * 0.3f), Offset(x - r * 0.02f, ey + r * 0.42f), strokeWidth = r * 0.025f, cap = StrokeCap.Round)
        }
    }
    // mũi / mỏ
    val ny = g.headCy + r * 0.38f
    if (species == "chick" || species == "owl") {
        blob(Path().apply { moveTo(-r * 0.12f, ny - r * 0.06f); lineTo(r * 0.12f, ny - r * 0.06f); lineTo(0f, ny + r * 0.16f); close() },
            Color(0xFFEDA43C), 1.1f)
    } else {
        drawOval(EYE, Offset(-r * 0.09f, ny - r * 0.05f), Size(r * 0.18f, r * 0.12f))
    }
    // miệng
    val my = ny + r * (if (species == "chick" || species == "owl") 0.22f else 0.12f)
    val mouth = Stroke(r * 0.06f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (p.yawn > 0.2f) {
        drawOval(Color(0xFF8E3B3B), Offset(-r * 0.11f, my - r * 0.02f), Size(r * 0.22f, r * 0.26f * p.yawn))
        drawOval(EYE, Offset(-r * 0.11f, my - r * 0.02f), Size(r * 0.22f, r * 0.26f * p.yawn), style = Stroke(r * 0.04f))
    } else when (expr) {
        "excited", "affectionate" -> {
            val path = Path().apply { moveTo(-r * 0.16f, my); quadraticBezierTo(0f, my + r * 0.3f, r * 0.16f, my); close() }
            drawPath(path, Color(0xFF8E3B3B)); drawPath(path, EYE, style = mouth)
            drawOval(Color(0xFFE9837D), Offset(-r * 0.07f, my + r * 0.08f), Size(r * 0.14f, r * 0.08f))
        }
        "surprised" -> drawOval(EYE, Offset(-r * 0.07f, my), Size(r * 0.14f, r * 0.17f))
        "thinking" -> drawLine(EYE, Offset(-r * 0.08f, my + r * 0.06f), Offset(r * 0.1f, my + r * 0.03f), strokeWidth = r * 0.06f, cap = StrokeCap.Round)
        "sleepy" -> drawOval(EYE, Offset(-r * 0.05f, my + r * 0.02f), Size(r * 0.1f, r * 0.08f))
        else -> if (species != "chick" && species != "owl") {
            val w = if (expr == "proud") 0.2f else 0.15f
            drawPath(Path().apply {
                moveTo(-r * w, my); quadraticBezierTo(-r * w / 2, my + r * 0.12f, 0f, my)
                quadraticBezierTo(r * w / 2, my + r * 0.12f, r * w, my)
            }, EYE, style = mouth)
        }
    }
    if (species == "cat") listOf(-1f, 1f).forEach { s ->
        repeat(2) { i -> drawLine(OUTLINE.copy(alpha = 0.6f), Offset(s * r * 0.52f, ny + i * 3f), Offset(s * r * 0.95f, ny - 2f + i * 5f), strokeWidth = 0.8f) }
    }
    if (expr == "thinking") drawCircle(OUTLINE.copy(alpha = 0.4f), 2f, Offset(r * 1.05f, g.headCy - r * 0.9f))
}

/**
 * Mắt kiểu anime: tròng dọc, mống mắt chuyển màu (theo bảng màu của loài), con ngươi,
 * 2 đốm sáng (lớn trên-trái, nhỏ dưới-phải), viền mi trên dày; mí khép theo [lid].
 */
private fun DrawScope.animeEye(cx: Float, cy: Float, er: Float, side: Float, pal: PetPalette, expr: String, lid: Float, time: Float) {
    val big = when (expr) { "excited", "surprised" -> 1.22f; "curious" -> if (side > 0) 1.15f else 0.95f; else -> 1f }
    val rx = er * 1.05f * big
    val ry = er * 1.38f * big * (1f - lid.coerceIn(0f, 1f))
    if (ry < er * 0.18f) {
        drawLine(EYE, Offset(cx - rx, cy + er * 0.2f), Offset(cx + rx, cy + er * 0.2f), strokeWidth = er * 0.55f, cap = StrokeCap.Round)
        return
    }
    val look = if (expr == "thinking") Offset(er * 0.3f, -er * 0.35f) else Offset.Zero
    val c = Offset(cx, cy) + look
    val iris = pal.accent.mix(pal.primary, 0.35f).shade(0.75f)
    drawOval(EYE, Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2))
    drawOval(Brush.verticalGradient(listOf(EYE.mix(iris, 0.35f), iris, iris.mix(Color.White, 0.45f)), c.y - ry * 0.7f, c.y + ry),
        Offset(c.x - rx * 0.78f, c.y - ry * 0.72f), Size(rx * 1.56f, ry * 1.62f))
    drawOval(EYE, Offset(c.x - rx * 0.36f, c.y - ry * 0.32f), Size(rx * 0.72f, ry * 0.8f))
    if (lid < 0.5f) {
        val tw = 1f + 0.08f * sin(time * 3f + side)
        drawOval(Color.White, Offset(c.x - rx * 0.7f, c.y - ry * 0.72f), Size(rx * 0.82f * tw, ry * 0.62f * tw))
        drawCircle(Color.White.copy(alpha = 0.9f), rx * 0.22f, Offset(c.x + rx * 0.38f, c.y + ry * 0.42f))
        if (expr == "excited") drawPath(starPath(Offset(c.x + rx * 0.05f, c.y + ry * 0.05f), rx * 0.32f, rx * 0.12f), Color.White.copy(alpha = 0.85f))
    }
    // viền mi trên dày, đuôi mi hất ra ngoài
    drawArc(EYE, 195f, 150f, false, Offset(c.x - rx * 1.08f, c.y - ry * 1.02f), Size(rx * 2.16f, ry * 2.1f), style = Stroke(er * 0.32f, cap = StrokeCap.Round))
    drawLine(EYE, Offset(c.x + side * rx * 0.95f, c.y - ry * 0.55f), Offset(c.x + side * rx * 1.35f, c.y - ry * 0.85f), strokeWidth = er * 0.22f, cap = StrokeCap.Round)
}

/** Biểu tượng cảm xúc kiểu manga quanh đầu. */
private fun DrawScope.drawEmote(g: Geo, kind: String, expr: String, time: Float, p: Pose) {
    val r = g.hr
    val anchor = Offset(r * 1.15f, g.headCy - r * 0.95f)
    val ink = OUTLINE
    when {
        kind == "!" || expr == "surprised" -> {
            val pop = 1f + 0.15f * sin(time * 14f)
            drawRoundRect(ink, Offset(anchor.x - 1.4f * pop, anchor.y - 9f * pop), Size(2.8f * pop, 7f * pop), CornerRadius(1.4f))
            drawCircle(ink, 1.6f * pop, Offset(anchor.x, anchor.y + 1.8f))
            // vạch giật mình
            listOf(-30f, 0f, 30f).forEach { a ->
                withTransform({ rotate(a, Offset(0f, g.headCy - r * 1.1f)) }) {
                    drawLine(ink.copy(alpha = 0.6f), Offset(0f, g.headCy - r * 1.25f), Offset(0f, g.headCy - r * 1.42f), strokeWidth = 1.2f, cap = StrokeCap.Round)
                }
            }
        }
        expr == "curious" -> {
            val bob = sin(time * 3f) * 1.2f
            drawArc(ink, 180f, 270f, false, Offset(anchor.x - 3.5f, anchor.y - 11f + bob), Size(7f, 7f), style = Stroke(2f, cap = StrokeCap.Round))
            drawLine(ink, Offset(anchor.x, anchor.y - 4f + bob), Offset(anchor.x, anchor.y - 1.5f + bob), strokeWidth = 2f, cap = StrokeCap.Round)
            drawCircle(ink, 1.2f, Offset(anchor.x, anchor.y + 1.8f + bob))
        }
        expr == "thinking" -> {
            drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(anchor.x - 7f, anchor.y - 9f), Size(15f, 8f), CornerRadius(4f))
            drawRoundRect(ink.copy(alpha = 0.6f), Offset(anchor.x - 7f, anchor.y - 9f), Size(15f, 8f), CornerRadius(4f), style = Stroke(0.8f))
            for (i in 0..2) drawCircle(ink.copy(alpha = if ((time * 3).toInt() % 3 >= i) 0.9f else 0.25f), 1.1f, Offset(anchor.x - 3f + i * 3.5f, anchor.y - 5f))
        }
        kind == "note" || expr == "happy" && p.tap > 0f -> {
            val ph = (time * 0.8f) % 1f
            val c = Offset(anchor.x + ph * 4f, anchor.y - ph * 10f)
            val a = 1f - ph
            drawOval(ink.copy(alpha = a), Offset(c.x - 2.2f, c.y - 1.4f), Size(4.4f, 2.8f))
            drawLine(ink.copy(alpha = a), Offset(c.x + 2f, c.y), Offset(c.x + 2f, c.y - 8f), strokeWidth = 1f)
            drawLine(ink.copy(alpha = a), Offset(c.x + 2f, c.y - 8f), Offset(c.x + 5f, c.y - 6f), strokeWidth = 1.2f)
        }
        expr == "excited" || expr == "proud" -> {
            // tia sáng hào hứng kiểu manga
            listOf(-1f, 1f).forEach { sd ->
                for (i in 0..2) {
                    val a = (-60f + i * 25f) * PI.toFloat() / 180f
                    val o = Offset(sd * (r * 1.15f + cos(a) * 3f), g.headCy - r * 0.5f + sin(a) * 6f)
                    drawLine(Color(0xFFE0A93B), o, o + Offset(sd * cos(a) * 4f, sin(a) * 4f), strokeWidth = 1.3f, cap = StrokeCap.Round)
                }
            }
        }
    }
}

private fun DrawScope.drawHeadExtras(species: String, g: Geo, pal: PetPalette, st: StageShape) {
    val r = g.hr
    if (species == "unicorn") {
        val top = g.headCy - r * 0.95f
        val horn = Path().apply { moveTo(-r * 0.13f, top + 2f); lineTo(0f, top - r * (0.55f + st.level * 0.05f)); lineTo(r * 0.13f, top + 2f); close() }
        blob(horn, pal.accent, 1.3f)
        // bờm
        listOf(-0.25f, 0.05f, 0.35f).forEachIndexed { i, x ->
            drawCircle(listOf(Color(0xFFF2B5D4), Color(0xFFB9D7F0), Color(0xFFF7E3A1))[i], r * 0.2f, Offset(r * x, top + r * 0.12f))
        }
    }
}

private fun DrawScope.drawOwlChest(g: Geo, pal: PetPalette) {
    oval(0f, g.bodyCy + g.st.bodyH * 0.08f, g.st.bodyW * 0.32f, g.st.bodyH * 0.36f, pal.secondary, outline = false)
    for (row in 0..2) for (i in -1..1) {
        val x = i * 4.5f + (row % 2) * 2.2f
        val y = g.bodyCy + row * 5f - 2f
        drawArc(pal.primary.copy(alpha = 0.55f), 20f, 140f, false, Offset(x - 2f, y - 1f), Size(4f, 3f), style = Stroke(0.9f))
    }
}

private fun DrawScope.drawOwlWingsBack(g: Geo, pal: PetPalette) = Unit

private fun DrawScope.drawEmblem(g: Geo, pal: PetPalette, st: StageShape) {
    // Master/Legend: huy hiệu vàng nhỏ trên ngực
    val c = Offset(-g.st.bodyW * 0.2f, g.bodyCy + g.st.bodyH * 0.05f)
    val star = starPath(c, 3.6f, 1.6f)
    drawPath(star, Color(0xFFF2C14E)); drawPath(star, OUTLINE.copy(alpha = 0.7f), style = Stroke(0.8f))
}

private fun starPath(c: Offset, ro: Float, ri: Float) = Path().apply {
    for (i in 0 until 10) {
        val a = -PI / 2 + i * PI / 5
        val rr = if (i % 2 == 0) ro else ri
        val x = c.x + (cos(a) * rr).toFloat(); val y = c.y + (sin(a) * rr).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

// ---------------------------------------------------------------- Vật phẩm đeo

private fun DrawScope.drawScarf(g: Geo, main: Color, accent: Color, stripes: Boolean, wind: Float = 0f) {
    val y = g.headCy + g.hr * 0.98f
    val w = g.st.bodyW * 0.44f
    val band = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-w, y - 3.5f, w, y + 3.5f), CornerRadius(3.5f))) }
    blob(band, main, 1.3f)
    val tail = Path().apply { moveTo(w * 0.25f, y + 1f); lineTo(w * 0.62f, y + 13f); lineTo(w * 0.2f, y + 14f); lineTo(w * 0.0f, y + 2f); close() }
    // đuôi khăn bay theo gió
    withTransform({ rotate(-wind * 14f, Offset(w * 0.12f, y + 1f)) }) {
        blob(tail, main, 1.3f)
        if (!stripes) drawLine(accent, Offset(w * 0.2f, y + 12f), Offset(w * 0.58f, y + 12f), strokeWidth = 1.4f)
    }
    if (stripes) listOf(-0.5f, 0f, 0.5f).forEach { k -> drawLine(accent, Offset(w * k, y - 3f), Offset(w * k, y + 3f), strokeWidth = 1.6f) }
}

private fun DrawScope.drawGlasses(g: Geo) {
    val r = g.hr; val ey = g.headCy + r * 0.1f
    listOf(-1f, 1f).forEach { s ->
        drawCircle(Color(0xFFBFE3F2).copy(alpha = 0.25f), r * 0.26f, Offset(s * r * 0.4f, ey))
        drawCircle(Color(0xFF5B4636), r * 0.26f, Offset(s * r * 0.4f, ey), style = Stroke(1.5f))
    }
    drawLine(Color(0xFF5B4636), Offset(-r * 0.14f, ey), Offset(r * 0.14f, ey), strokeWidth = 1.4f)
}

private fun DrawScope.drawScholarHat(g: Geo) {
    val r = g.hr; val top = g.headCy - r * 0.86f
    blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-r * 0.45f, top - 4f, r * 0.45f, top + 4f), CornerRadius(2f))) }, Color(0xFF2F3B36), 1.2f)
    blob(Path().apply { moveTo(-r * 0.95f, top - 5f); lineTo(0f, top - 11f); lineTo(r * 0.95f, top - 5f); lineTo(0f, top + 1f); close() }, Color(0xFF26302C), 1.2f)
    drawLine(Color(0xFFD9A84E), Offset(r * 0.1f, top - 6f), Offset(r * 0.7f, top + 6f), strokeWidth = 1.2f)
    drawCircle(Color(0xFFD9A84E), 1.8f, Offset(r * 0.7f, top + 7f))
}

private fun DrawScope.drawExplorerHat(g: Geo) {
    val r = g.hr; val top = g.headCy - r * 0.82f
    blob(ovalPath(0f, top + 2f, r * 1.05f, 4.5f), Color(0xFFC7A46A), 1.3f)
    blob(Path().apply { moveTo(-r * 0.55f, top + 2f); quadraticBezierTo(-r * 0.5f, top - 13f, 0f, top - 13f); quadraticBezierTo(r * 0.5f, top - 13f, r * 0.55f, top + 2f); close() }, Color(0xFFD5B57A), 1.3f)
    drawLine(Color(0xFF7A5A33), Offset(-r * 0.53f, top - 1.5f), Offset(r * 0.53f, top - 1.5f), strokeWidth = 2.4f)
}

private fun DrawScope.drawBow(g: Geo) {
    val r = g.hr; val c = Offset(r * 0.55f, g.headCy - r * 0.82f)
    val pink = Color(0xFFF29CB6)
    blob(Path().apply { moveTo(c.x, c.y); lineTo(c.x - 7f, c.y - 5f); lineTo(c.x - 7f, c.y + 5f); close() }, pink, 1.1f)
    blob(Path().apply { moveTo(c.x, c.y); lineTo(c.x + 7f, c.y - 5f); lineTo(c.x + 7f, c.y + 5f); close() }, pink, 1.1f)
    drawCircle(Color(0xFFFFE08A), 2.4f, c); drawCircle(OUTLINE.copy(alpha = 0.7f), 2.4f, c, style = Stroke(0.8f))
    listOf(-1f, 1f).forEach { s -> drawCircle(Color(0xFF8CC08F), 1.6f, Offset(c.x + s * 4f, c.y + 6f)) }
}

private fun DrawScope.drawCrown(g: Geo, time: Float) {
    val r = g.hr; val base = g.headCy - r * 0.85f
    val gold = Color(0xFFF2C14E)
    val path = Path().apply {
        moveTo(-r * 0.45f, base + 2f); lineTo(-r * 0.5f, base - 9f); lineTo(-r * 0.22f, base - 3f); lineTo(0f, base - 12f)
        lineTo(r * 0.22f, base - 3f); lineTo(r * 0.5f, base - 9f); lineTo(r * 0.45f, base + 2f); close()
    }
    blob(path, gold, 1.2f)
    drawCircle(Color(0xFFE05A6B), 1.8f, Offset(0f, base - 3f))
    drawCircle(Color.White.copy(alpha = 0.6f + sin(time * 3f) * 0.3f), 1.1f, Offset(0f, base - 12f))
}

private fun DrawScope.drawBackpack(g: Geo) {
    val x = -g.st.bodyW * 0.52f; val y = g.bodyCy - 4f
    blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(x - 7f, y - 9f, x + 6f, y + 9f), CornerRadius(4f))) }, Color(0xFFD08A4E), 1.3f)
    blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(x - 6f, y - 9f, x + 5f, y - 2f), CornerRadius(3f))) }, Color(0xFFB8733C), 1.1f)
}

private fun DrawScope.drawWings(g: Geo, time: Float) {
    val flap = sin(time * 3f) * 6f
    listOf(-1f, 1f).forEach { s ->
        withTransform({ rotate(s * flap, Offset(s * 6f, g.bodyCy - 6f)) }) {
            val path = Path().apply {
                moveTo(s * 6f, g.bodyCy - 6f)
                cubicTo(s * 30f, g.bodyCy - 34f, s * 42f, g.bodyCy - 14f, s * 34f, g.bodyCy + 2f)
                cubicTo(s * 24f, g.bodyCy - 2f, s * 16f, g.bodyCy + 4f, s * 6f, g.bodyCy - 2f); close()
            }
            drawPath(path, Brush.linearGradient(listOf(Color(0xFFE9E1FF), Color(0xFFCDEBFA)), Offset(0f, g.bodyCy - 30f), Offset(s * 40f, g.bodyCy)), alpha = 0.92f)
            drawPath(path, OUTLINE.copy(alpha = 0.5f), style = Stroke(1.2f))
        }
    }
}

// ---------------------------------------------------------------- Hiệu ứng

private fun DrawScope.drawSparkles(g: Geo, pal: PetPalette, time: Float, k: Float) {
    for (i in 0 until 6) {
        val a = time * 0.5f + i * (2 * PI.toFloat() / 6)
        val cy = (g.headCy + g.bodyCy) / 2
        val c = Offset(cos(a) * (g.st.bodyW * 0.5f + g.hr + 8f), cy + sin(a) * (g.hr + g.st.bodyH * 0.55f))
        val tw = (sin(time * 4f + i) + 1) / 2
        drawPath(starPath(c, 2.5f + tw * 1.5f, 1f), Color(0xFFF6D77C).copy(alpha = 0.5f + tw * 0.5f * k))
    }
}

private fun DrawScope.drawZzz(g: Geo, time: Float) {
    for (i in 0..2) {
        val ph = (time * 0.5f + i / 3f) % 1f
        val x = g.hr * 0.9f + ph * 12f; val y = g.headCy - g.hr * 0.9f - ph * 18f
        val sz = 3f + i * 1.2f
        drawPath(Path().apply { moveTo(x, y); lineTo(x + sz, y); lineTo(x, y + sz); lineTo(x + sz, y + sz) },
            OUTLINE.copy(alpha = 1f - ph), style = Stroke(1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawHearts(g: Geo, time: Float) {
    for (i in 0..1) {
        val ph = (time * 0.6f + i * 0.5f) % 1f
        val c = Offset((if (i == 0) -1 else 1) * g.hr * 1.05f, g.headCy - g.hr * 0.6f - ph * 14f)
        val s = 2.8f
        val path = Path().apply {
            moveTo(c.x, c.y + s); cubicTo(c.x - s * 2, c.y - s * 0.2f, c.x - s, c.y - s * 1.6f, c.x, c.y - s * 0.6f)
            cubicTo(c.x + s, c.y - s * 1.6f, c.x + s * 2, c.y - s * 0.2f, c.x, c.y + s); close()
        }
        drawPath(path, Color(0xFFE76F7E).copy(alpha = 1f - ph * 0.8f))
    }
}

private fun DrawScope.drawConfetti(time: Float) {
    val colors = listOf(Color(0xFFF2C14E), Color(0xFF16845D), Color(0xFFE76F7E), Color(0xFF7DB7E8))
    for (i in 0 until 14) {
        val x = -45f + (i * 37 % 90)
        val y = -110f + ((time * 40f + i * 23) % 100f)
        withTransform({ rotate(time * 120f + i * 40, Offset(x, y)) }) { drawRect(colors[i % 4], Offset(x - 1.5f, y - 1f), Size(3f, 2f)) }
    }
}

// ---------------------------------------------------------------- Nội thất trong phòng (vật phẩm "world")

private fun DrawScope.drawFurniture(items: List<String>) {
    val w = size.width; val h = size.height; val u = min(w / 100f, h / 122f)
    val floor = h * 0.9f
    fun at(x: Float, block: DrawScope.() -> Unit) = translate(x, floor) { scale(u, u, Offset.Zero) { block() } }
    if ("tree_apple" in items) at(w * 0.1f) { drawItemShape("tree_apple") }
    if ("lamp_warm" in items) at(w * 0.88f) { drawItemShape("lamp_warm") }
    if ("bed_mossy" in items) at(w * 0.2f) { drawItemShape("bed_mossy") }
    if ("sofa_forest" in items) at(w * 0.8f) { drawItemShape("sofa_forest") }
    if ("pond_little" in items) at(w * 0.72f) { drawItemShape("pond_little") }
}

/** Vẽ một vật phẩm đứng riêng (nội thất hoặc biểu tượng túi đồ). Gốc = mặt đất giữa vật phẩm. */
fun DrawScope.drawItemShape(id: String) {
    when (id) {
        "tree_apple" -> {
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-3f, -26f, 3f, 0f), CornerRadius(1.5f))) }, Color(0xFF8A6446), 1.2f)
            blob(ovalPath(0f, -36f, 16f, 14f), Color(0xFF6DAA6B), 1.3f)
            listOf(-7f to -38f, 5f to -33f, 1f to -44f).forEach { (x, y) -> drawCircle(Color(0xFFE0574F), 2.2f, Offset(x, y)) }
        }
        "lamp_warm" -> {
            drawCircle(Brush.radialGradient(listOf(Color(0x55FFD98A), Color.Transparent), Offset(0f, -34f), 20f), 20f, Offset(0f, -34f))
            drawLine(OUTLINE, Offset(0f, 0f), Offset(0f, -30f), strokeWidth = 1.6f)
            blob(Path().apply { moveTo(-8f, -28f); lineTo(-5f, -40f); lineTo(5f, -40f); lineTo(8f, -28f); close() }, Color(0xFFF2D28C), 1.2f)
            blob(ovalPath(0f, -1f, 6f, 1.6f), Color(0xFF6F5A48), 1f)
        }
        "bed_mossy" -> {
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-14f, -9f, 14f, 0f), CornerRadius(4f))) }, Color(0xFF8BB07A), 1.3f)
            blob(ovalPath(-7f, -9f, 6f, 3f), Color(0xFFF4EBDD), 1.1f)
        }
        "sofa_forest" -> {
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-15f, -20f, 15f, -6f), CornerRadius(5f))) }, Color(0xFF2E7457), 1.3f)
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-17f, -12f, 17f, 0f), CornerRadius(4f))) }, Color(0xFF3B8A69), 1.3f)
        }
        "pond_little" -> {
            blob(ovalPath(0f, -2f, 16f, 4f), Color(0xFF9ED0DA), 1.2f)
            drawOval(Color.White.copy(alpha = 0.5f), Offset(-6f, -4f), Size(6f, 1.5f))
        }
        "chest_basic" -> {
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-12f, -16f, 12f, 0f), CornerRadius(3f))) }, Color(0xFFB57C46), 1.3f)
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-12f, -20f, 12f, -12f), CornerRadius(4f))) }, Color(0xFFC98E55), 1.3f)
            blob(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(-2.5f, -14f, 2.5f, -8f), CornerRadius(1f))) }, Color(0xFFF2C14E), 1f)
        }
        else -> {
            // Đồ đeo: vẽ trên một "ma-nơ-canh" nhạt màu để thấy rõ vị trí đeo
            val st = StageShape(13f, 18f, 12f, 1)
            val g = Geo(st, Pose())
            val ghost = Color(0xFFE8E2D6)
            scale(0.82f, 0.82f, Offset.Zero) {
                if (id == "wings_dream") drawWings(g, 0f)
                if (id == "backpack_mini") drawBackpack(g)
                drawOval(ghost, Offset(-st.bodyW / 2, g.bodyCy - st.bodyH / 2), Size(st.bodyW, st.bodyH))
                drawOval(ghost, Offset(-g.hr * 1.1f, g.headCy - g.hr), Size(g.hr * 2.2f, g.hr * 2f))
                when (id) {
                    "outfit_signature_scarf" -> drawScarf(g, Color(0xFFE0B354), Color(0xFF1F7A57), false)
                    "scarf_winter" -> drawScarf(g, Color(0xFFC85A4E), Color.White, true)
                    "hat_scholar" -> drawScholarHat(g)
                    "hat_explorer" -> drawExplorerHat(g)
                    "glasses_round" -> drawGlasses(g)
                    "crown_legend" -> drawCrown(g, 0.5f)
                    "bow_garden" -> drawBow(g)
                }
            }
        }
    }
}

/** Biểu tượng vật phẩm vẽ bằng vector (thay ảnh PNG trong gói). */
@Composable
fun ItemIcon2D(id: String, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = min(this.size.width, this.size.height) / 44f
        translate(this.size.width / 2, this.size.height * 0.95f) { scale(u, u, Offset.Zero) { drawItemShape(id) } }
    }
}

@Suppress("unused") private val keepBlend = BlendMode.SrcOver
