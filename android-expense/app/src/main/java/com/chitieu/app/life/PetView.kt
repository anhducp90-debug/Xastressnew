package com.chitieu.app.life

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ================================================================ Tải asset (có cache)

object AssetCache {
    private val models = LruCache<String, Model>(16)
    private val bitmaps = LruCache<String, Bitmap>(24)

    /** Lấy ngay nếu đã có trong bộ nhớ đệm (không phải chờ khung hình kế tiếp). */
    fun peek(path: String): Model? = models.get(path)

    /** Đọc GLB theo đường dẫn trong catalog. Ném lỗi nếu file thiếu hoặc hỏng (để hiện ảnh dự phòng). */
    suspend fun model(context: Context, path: String): Model = models.get(path) ?: withContext(Dispatchers.IO) {
        val bytes = context.assets.open(packPath(path)).use { it.readBytes() }
        Glb.parse(bytes).also { models.put(path, it) }
    }

    suspend fun bitmap(context: Context, path: String): Bitmap? = bitmaps.get(path) ?: withContext(Dispatchers.IO) {
        runCatching { context.assets.open(packPath(path)).use { BitmapFactory.decodeStream(it) } }.getOrNull()?.also { bitmaps.put(path, it) }
    }
}

// ================================================================ Hoạt ảnh theo công thức trong animations.json

data class PetPose(val yOffset: Float = 0f, val rotZ: Float = 0f, val scale: Float = 1f)

object PetAnim {
    fun sample(clip: AnimClip?, t: Float): PetPose {
        if (clip == null) return PetPose(yOffset = sin(t * 2.1f) * 0.035f)
        val p = if (clip.loop) (t % clip.duration) / clip.duration else (t / clip.duration).coerceIn(0f, 1f)
        val rz = Math.toRadians(clip.rotZDeg.toDouble()).toFloat()
        return when (clip.cycle) {
            "ease_out_back" -> { // nhảy
                val k = sin(PI.toFloat() * p)
                PetPose(max(0f, k) * clip.yOffset, 0f, 1f + (clip.scalePeak - 1f) * max(0f, k))
            }
            "pop" -> PetPose(
                max(0f, sin(2 * PI.toFloat() * p)) * clip.yOffset,
                sin(4 * PI.toFloat() * p) * rz * (1 - p),
                1f + (clip.scalePeak - 1f) * max(0f, sin(PI.toFloat() * p)),
            )
            "ease_in_out" -> PetPose(0f, sin(t * 5f) * Math.toRadians(clip.swayDeg.toDouble()).toFloat() * (1 - p), 1f)
            "slow_sin" -> PetPose(sin(t * 0.7f) * clip.yBob, sin(t * 0.7f) * rz, 1f)
            else -> {
                val w = 2 * PI.toFloat() / clip.duration
                PetPose(sin(t * w) * clip.yBob, sin(t * w * 0.6f) * rz, 1f)
            }
        }
    }
}

// ================================================================ Bộ dựng phần mềm (Canvas)

class SceneObject(val model: Model, val hiddenParts: Set<Int> = emptySet(), val followsPet: Boolean = true, val cull: Boolean = true)

class PetRenderer {
    private var verts = FloatArray(0)
    private var colors = IntArray(0)
    private var order = IntArray(0)
    private var depth = FloatArray(0)
    private var shade = IntArray(0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /**
     * Vẽ cảnh. [frame] = hộp không gian cần lấp vừa khung hình (cố định để thấy được thú lớn dần),
     * [pivotX/Z] = tâm xoay của thú, [yaw]/[pitch] = góc nhìn.
     */
    fun draw(canvas: Canvas, w: Float, h: Float, objs: List<SceneObject>, pose: PetPose, yaw: Float, pitch: Float, frame: Bounds, pivotX: Float, pivotZ: Float) {
        val total = objs.sumOf { it.model.triCount }
        if (verts.size < total * 6) {
            verts = FloatArray(total * 6); colors = IntArray(total * 3); order = IntArray(total); depth = FloatArray(total); shade = IntArray(total)
        }
        val scale = minOf(w / (frame.maxX - frame.minX), h / (frame.maxY - frame.minY)) * 0.92f
        val cy = (frame.minY + frame.maxY) / 2
        val cyw = sin(yaw); val cyc = cos(yaw); val ps = sin(pitch); val pc = cos(pitch)
        val rs = sin(pose.rotZ); val rc = cos(pose.rotZ)
        val lx = -0.35f; val ly = 0.78f; val lz = 0.52f
        var n = 0
        val tv = FloatArray(9)
        for (o in objs) {
            val m = o.model
            for (t in 0 until m.triCount) {
                if (m.part[t] in o.hiddenParts) continue
                for (v in 0 until 3) {
                    var x = m.pos[t * 9 + v * 3] - pivotX; var y = m.pos[t * 9 + v * 3 + 1]; var z = m.pos[t * 9 + v * 3 + 2] - pivotZ
                    if (o.followsPet) {
                        x *= pose.scale; y *= pose.scale; z *= pose.scale
                        val nx = x * rc - y * rs; val ny = x * rs + y * rc   // lắc quanh chân
                        x = nx; y = ny + pose.yOffset
                    }
                    val rx = x * cyc + z * cyw; val rz = -x * cyw + z * cyc  // xoay ngang
                    val ry2 = (y - cy) * pc - rz * ps; val rz2 = (y - cy) * ps + rz * pc // nghiêng
                    tv[v * 3] = rx; tv[v * 3 + 1] = ry2; tv[v * 3 + 2] = rz2
                }
                val ax = tv[3] - tv[0]; val ay = tv[4] - tv[1]; val az = tv[5] - tv[2]
                val bx = tv[6] - tv[0]; val by = tv[7] - tv[1]; val bz = tv[8] - tv[2]
                var nx = ay * bz - az * by; var ny = az * bx - ax * bz; var nz = ax * by - ay * bx
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                if (len < 1e-9f) continue
                nx /= len; ny /= len; nz /= len
                if (o.cull && nz < 0f) continue
                if (nz < 0f) { nx = -nx; ny = -ny; nz = -nz }
                val diff = max(0f, nx * lx + ny * ly + nz * lz)
                val k = 0.62f + 0.38f * diff + 0.06f * (1 - abs(nz))
                val c = m.color[t]
                val r = ((c shr 16 and 0xFF) * k).toInt().coerceAtMost(255)
                val g = ((c shr 8 and 0xFF) * k).toInt().coerceAtMost(255)
                val b = ((c and 0xFF) * k).toInt().coerceAtMost(255)
                shade[n] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                for (v in 0 until 3) {
                    verts[n * 6 + v * 2] = w / 2 + tv[v * 3] * scale
                    verts[n * 6 + v * 2 + 1] = h / 2 - tv[v * 3 + 1] * scale
                }
                depth[n] = tv[2] + tv[5] + tv[8]
                order[n] = n
                n++
            }
        }
        // Vẽ từ xa đến gần (thuật toán hoạ sĩ)
        val idx = (0 until n).sortedBy { depth[it] }
        if (Build.VERSION.SDK_INT >= 29) {
            val out = FloatArray(n * 6); val col = IntArray(n * 3)
            idx.forEachIndexed { i, s ->
                System.arraycopy(verts, s * 6, out, i * 6, 6)
                col[i * 3] = shade[s]; col[i * 3 + 1] = shade[s]; col[i * 3 + 2] = shade[s]
            }
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, n * 6, out, 0, null, 0, col, 0, null, 0, 0, paint)
        } else {
            paint.style = Paint.Style.FILL
            for (s in idx) {
                path.reset()
                path.moveTo(verts[s * 6], verts[s * 6 + 1]); path.lineTo(verts[s * 6 + 2], verts[s * 6 + 3]); path.lineTo(verts[s * 6 + 4], verts[s * 6 + 5]); path.close()
                paint.color = shade[s]
                canvas.drawPath(path, paint)
            }
        }
    }
}

// ================================================================ Compose

/** Điều khiển hoạt ảnh của thú (chạm, nhận thưởng, lên cấp…). */
class PetController {
    var clipId by mutableStateOf("idle")
        private set
    var startedAt by mutableLongStateOf(0L)
        private set
    var restClip = "idle"
    fun play(id: String) { clipId = id; startedAt = AnimClock.nanos() }
}

/**
 * Thú cưng 3D. Tải mô hình theo giai đoạn từ catalog; lỗi thì hiện ảnh chân dung (dự phòng).
 * [frameHeight] = chiều cao khung cố định (để giai đoạn lớn hơn trông to hơn), null = vừa khít mô hình.
 */
@Composable
fun Pet3D(
    character: CharacterDef,
    stageId: String,
    equipped: List<String>,
    catalog: Catalog,
    modifier: Modifier = Modifier,
    controller: PetController = remember { PetController() },
    furniture: List<String> = emptyList(),
    frameHeight: Float? = null,
    interactive: Boolean = true,
    onTap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val path = character.stageModels[stageId] ?: character.stageModels.values.first()
    var model by remember(path) { mutableStateOf(AssetCache.peek(path)) }
    var failed by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path) {
        failed = false
        if (model != null) return@LaunchedEffect
        model = runCatching { AssetCache.model(context, path) }.onFailure { failed = true }.getOrNull()
    }
    // Vật phẩm có mô hình thật (asset_status khác "export_required") được tải từ gói
    var realItems by remember { mutableStateOf<Map<String, Model>>(emptyMap()) }
    LaunchedEffect(equipped, furniture) {
        realItems = (equipped + furniture).mapNotNull { id ->
            val item = catalog.item(id)?.takeIf { it.hasRealModel } ?: return@mapNotNull null
            runCatching { id to AssetCache.model(context, item.assetPath) }.getOrNull()
        }.toMap()
    }
    val renderer = remember { PetRenderer() }
    var yaw by remember { mutableFloatStateOf(-0.35f) }
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { time = it } }

    Box(modifier, contentAlignment = Alignment.Center) {
        val m = model
        when {
            failed -> PetPortrait(character, Modifier.fillMaxSize(0.8f).graphicsLayer {
                translationY = sin(time / 1e9f * 2.1f) * 6f
            })
            m == null -> CircularProgressIndicator(Modifier.size(28.dp))
            else -> {
                val scene = remember(m, equipped, furniture, realItems) { buildScene(catalog, m, equipped, furniture, realItems) }
                val frame = remember(m, frameHeight, furniture) {
                    val b = scene.fold(m.bounds) { acc, o -> acc.union(o.model.bounds) }
                    if (frameHeight == null) b else {
                        val half = max(frameHeight * 0.62f, max(abs(b.minX), abs(b.maxX)))
                        Bounds(-half, -0.05f, b.minZ, half, frameHeight, b.maxZ)
                    }
                }
                androidx.compose.foundation.Canvas(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (interactive) Modifier
                                .pointerInput(Unit) { detectDragGestures { _, d -> yaw += d.x / 180f } }
                                .pointerInput(onTap) { detectTapGestures { onTap?.invoke() } }
                            else Modifier
                        )
                ) {
                    val clip = catalog.clips[controller.clipId]
                    val t = (time - controller.startedAt).coerceAtLeast(0) / 1e9f
                    val active = if (clip != null && !clip.loop && t > clip.duration) catalog.clips[controller.restClip] else clip
                    val tt = if (active === clip) t else time / 1e9f
                    val pose = PetAnim.sample(active, tt)
                    drawIntoCanvas {
                        renderer.draw(it.nativeCanvas, size.width, size.height, scene, pose, yaw, 0.12f, frame, m.bounds.cx, m.bounds.cz)
                    }
                }
            }
        }
    }
}

/** Thú + đồ đang mặc + nội thất. Khăn đặc trưng là một phần có sẵn trong mô hình ("scarf_collar"). */
fun buildScene(
    catalog: Catalog, pet: Model, equipped: List<String>, furniture: List<String>,
    realItems: Map<String, Model> = emptyMap(),
): List<SceneObject> {
    val hidden = if ("outfit_signature_scarf" in equipped) emptySet()
    else pet.partNames.indices.filter { pet.partNames[it] == "scarf_collar" }.toSet()
    val objs = mutableListOf(SceneObject(pet, hidden))
    for (id in equipped) {
        val item = catalog.item(id) ?: continue
        if (id == "outfit_signature_scarf") continue
        val real = realItems[id]
        if (item.hasRealModel && real != null) objs += SceneObject(attach(real, item.slot, pet, item.category), cull = true)
        else ItemMeshes.wearable(id, pet)?.let { objs += SceneObject(it, cull = false) }
    }
    for (id in furniture) {
        val item = catalog.item(id)
        val real = realItems[id]
        val slot = ItemMeshes.roomSlots[id]
        if (item != null && item.hasRealModel && real != null && slot != null) {
            // Nội thất thật: đáy ở y = 0, đặt vào vị trí cố định trong phòng
            objs += SceneObject(translated(real, slot.first * pet.bounds.sizeY, 0f, slot.second * pet.bounds.sizeY), followsPet = false, cull = true)
        } else ItemMeshes.furniture(id, pet.bounds.sizeY)?.let { objs += SceneObject(it, followsPet = false, cull = false) }
    }
    return objs
}

/** Đặt một mô hình vật phẩm thật (khi gói có file thật) vào điểm gắn của nhân vật. */
fun attach(item: Model, slot: String, pet: Model, category: String = ""): Model {
    // Quy ước gói v4: gốc toạ độ của vật phẩm là điểm gắn (xem docs/CHATGPT_ASSET_PROMPT.md, Phần 1)
    val head = pet.partBounds("head") ?: pet.bounds
    val body = pet.partBounds("body") ?: pet.bounds
    val collar = pet.partBounds("scarf_collar")
    val eye = pet.partBounds("eye") ?: pet.partBounds("eye_1")
    val (ax, ay, az) = when {
        category == "glasses" -> Triple(head.cx, eye?.cy ?: head.cy, head.maxZ)   // giữa hai tròng ↔ ngang mắt, sát mặt
        slot == "head" -> Triple(head.cx, head.maxY, head.cz)                       // đáy mũ ↔ đỉnh đầu
        slot == "neck" -> Triple(head.cx, collar?.cy ?: head.minY, head.cz)          // tâm vòng khăn ↔ cổ
        slot == "back" || slot == "special" -> Triple(body.cx, body.cy, body.minZ)   // mặt gắn ↔ lưng
        else -> Triple(body.cx, body.cy, body.cz)
    }
    return translated(item, ax, ay, az)
}

/** Dời mô hình để gốc toạ độ của nó tới (x, y, z). */
fun translated(m: Model, x: Float, y: Float, z: Float): Model {
    val p = m.pos.copyOf()
    for (i in p.indices step 3) { p[i] += x; p[i + 1] += y; p[i + 2] += z }
    return Model(p, m.color, m.part, m.partNames)
}

/** Ảnh chân dung 2D (từ gói) — dùng cho danh sách và làm dự phòng khi 3D lỗi. */
@Composable
fun PetPortrait(character: CharacterDef, modifier: Modifier = Modifier, size: Dp? = null) {
    val context = LocalContext.current
    var bmp by remember(character.portrait) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(character.portrait) { bmp = AssetCache.bitmap(context, character.portrait) }
    val mod = if (size != null) modifier.size(size) else modifier
    bmp?.let { Image(it.asImageBitmap(), contentDescription = character.name.get(), modifier = mod) } ?: Box(mod)
}
