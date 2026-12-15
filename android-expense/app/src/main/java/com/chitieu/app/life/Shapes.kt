package com.chitieu.app.life

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Dựng lưới tam giác từ khối cơ bản (dùng cho hình tạm của vật phẩm). */
class MeshBuilder {
    private val pos = ArrayList<Float>()
    private val col = ArrayList<Int>()
    private val part = ArrayList<Int>()
    private val names = ArrayList<String>()
    private var cur = -1

    fun part(name: String): MeshBuilder { names += name; cur = names.size - 1; return this }

    fun tri(a: FloatArray, b: FloatArray, c: FloatArray, color: Int) {
        if (cur < 0) part("shape")
        for (v in listOf(a, b, c)) { pos += v[0]; pos += v[1]; pos += v[2] }
        col += color; part += cur
    }

    private fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, color: Int) { tri(a, b, c, color); tri(a, c, d, color) }

    /** Elip (cầu) tâm (cx,cy,cz), bán kính (rx,ry,rz). */
    fun ellipsoid(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, color: Int, seg: Int = 12, ring: Int = 8) {
        fun p(i: Int, j: Int): FloatArray {
            val th = PI * j / ring; val ph = 2 * PI * i / seg
            return floatArrayOf(cx + (rx * sin(th) * cos(ph)).toFloat(), cy + (ry * cos(th)).toFloat(), cz + (rz * sin(th) * sin(ph)).toFloat())
        }
        for (j in 0 until ring) for (i in 0 until seg) quad(p(i, j), p(i + 1, j), p(i + 1, j + 1), p(i, j + 1), color)
    }

    /** Trụ/nón theo trục Y từ y0 lên y1 với bán kính r0 (đáy), r1 (đỉnh). */
    fun cylinder(cx: Float, y0: Float, cz: Float, r0: Float, r1: Float, h: Float, color: Int, seg: Int = 16, caps: Boolean = true) {
        fun p(i: Int, y: Float, r: Float): FloatArray {
            val a = 2 * PI * i / seg
            return floatArrayOf(cx + (r * cos(a)).toFloat(), y, cz + (r * sin(a)).toFloat())
        }
        for (i in 0 until seg) {
            quad(p(i, y0, r0), p(i + 1, y0, r0), p(i + 1, y0 + h, r1), p(i, y0 + h, r1), color)
            if (caps) {
                tri(floatArrayOf(cx, y0 + h, cz), p(i + 1, y0 + h, r1), p(i, y0 + h, r1), color)
                tri(floatArrayOf(cx, y0, cz), p(i, y0, r0), p(i + 1, y0, r0), color)
            }
        }
    }

    /** Vòng xuyến nằm ngang (trục Y) hoặc đứng (trục Z) quanh tâm. */
    fun torus(cx: Float, cy: Float, cz: Float, big: Float, small: Float, color: (Int) -> Int, vertical: Boolean = false, seg: Int = 20, side: Int = 8) {
        fun p(i: Int, j: Int): FloatArray {
            val u = 2 * PI * i / seg; val v = 2 * PI * j / side
            val r = big + small * cos(v)
            val a = (r * cos(u)).toFloat(); val b = (r * sin(u)).toFloat(); val h = (small * sin(v)).toFloat()
            return if (vertical) floatArrayOf(cx + a, cy + b, cz + h) else floatArrayOf(cx + a, cy + h, cz + b)
        }
        for (i in 0 until seg) for (j in 0 until side) quad(p(i, j), p(i + 1, j), p(i + 1, j + 1), p(i, j + 1), color(i))
    }

    fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, color: Int) {
        val x0 = cx - sx / 2; val x1 = cx + sx / 2; val y0 = cy - sy / 2; val y1 = cy + sy / 2; val z0 = cz - sz / 2; val z1 = cz + sz / 2
        fun v(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)
        quad(v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1), color)
        quad(v(x1, y0, z0), v(x0, y0, z0), v(x0, y1, z0), v(x1, y1, z0), color)
        quad(v(x0, y1, z1), v(x1, y1, z1), v(x1, y1, z0), v(x0, y1, z0), color)
        quad(v(x0, y0, z0), v(x1, y0, z0), v(x1, y0, z1), v(x0, y0, z1), color)
        quad(v(x1, y0, z1), v(x1, y0, z0), v(x1, y1, z0), v(x1, y1, z1), color)
        quad(v(x0, y0, z0), v(x0, y0, z1), v(x0, y1, z1), v(x0, y1, z0), color)
    }

    fun build() = Model(pos.toFloatArray(), col.toIntArray(), part.toIntArray(), names.ifEmpty { listOf("shape") })
}

private fun c(hex: Long) = hex.toInt()

/**
 * Hình tạm cho vật phẩm khi gói chưa có mô hình thật (asset_status = "export_required").
 * Đồ mặc được gắn theo điểm trên cơ thể nhân vật (đầu, mắt, cổ, lưng); nội thất đặt quanh phòng.
 */
object ItemMeshes {
    /** Đồ mặc, toạ độ theo không gian của nhân vật [char]. Trả null nếu không vẽ hình riêng. */
    fun wearable(id: String, char: Model): Model? {
        val head = char.partBounds("head") ?: char.bounds
        val body = char.partBounds("body") ?: char.bounds
        val eye = char.partBounds("eye") ?: char.partBounds("eye_1")
        val collar = char.partBounds("scarf_collar")
        val hr = (head.maxX - head.minX) / 2
        val top = head.maxY
        val b = MeshBuilder().part(id)
        when (id) {
            "hat_scholar" -> {
                b.cylinder(head.cx, top - hr * 0.25f, head.cz, hr * 0.62f, hr * 0.6f, hr * 0.32f, c(0xFF1E3A30))
                b.box(head.cx, top + hr * 0.1f, head.cz, hr * 1.5f, hr * 0.06f, hr * 1.5f, c(0xFF173027))
                b.ellipsoid(head.cx + hr * 0.7f, top + hr * 0.02f, head.cz + hr * 0.7f, hr * 0.07f, hr * 0.12f, hr * 0.07f, c(0xFFDDB45A), 8, 6)
            }
            "hat_explorer" -> {
                b.cylinder(head.cx, top - hr * 0.2f, head.cz, hr * 1.05f, hr * 1.05f, hr * 0.05f, c(0xFFC8A97A))
                b.cylinder(head.cx, top - hr * 0.2f, head.cz, hr * 0.62f, hr * 0.5f, hr * 0.5f, c(0xFFD2B788))
                b.cylinder(head.cx, top - hr * 0.16f, head.cz, hr * 0.64f, hr * 0.62f, hr * 0.12f, c(0xFF6B4E2E), caps = false)
            }
            "glasses_round" -> {
                val e = eye ?: Bounds(head.cx - hr * 0.4f, head.cy, head.maxZ - hr * 0.2f, head.cx - hr * 0.2f, head.cy + hr * 0.1f, head.maxZ)
                val ey = e.cy; val ez = head.maxZ + hr * 0.02f; val dx = hr * 0.36f
                b.torus(head.cx - dx, ey, ez, hr * 0.2f, hr * 0.035f, { c(0xFF2F2B28) }, vertical = true, seg = 16, side = 6)
                b.torus(head.cx + dx, ey, ez, hr * 0.2f, hr * 0.035f, { c(0xFF2F2B28) }, vertical = true, seg = 16, side = 6)
                b.box(head.cx, ey + hr * 0.04f, ez, hr * 0.32f, hr * 0.04f, hr * 0.04f, c(0xFF2F2B28))
            }
            "scarf_winter" -> {
                val y = collar?.cy ?: head.minY
                val r = ((collar?.let { (it.maxX - it.minX) / 2 } ?: hr * 0.8f) * 1.02f)
                b.torus(head.cx, y, head.cz, r, hr * 0.14f, { i -> if (i % 4 < 2) c(0xFFD9675F) else c(0xFFF6EEDC) })
                b.box(head.cx + r * 0.35f, y - hr * 0.35f, head.cz + r * 0.95f, hr * 0.22f, hr * 0.6f, hr * 0.1f, c(0xFFD9675F))
            }
            "backpack_mini" -> {
                val z = body.minZ - hr * 0.18f
                b.box(body.cx, body.cy + hr * 0.1f, z, hr * 1.0f, hr * 1.05f, hr * 0.42f, c(0xFF8B6A43))
                b.box(body.cx, body.cy + hr * 0.45f, z - hr * 0.05f, hr * 1.04f, hr * 0.35f, hr * 0.46f, c(0xFF6F5233))
                b.box(body.cx, body.cy - hr * 0.1f, z - hr * 0.23f, hr * 0.45f, hr * 0.3f, hr * 0.06f, c(0xFFDDB45A))
            }
            "crown_legend" -> {
                b.cylinder(head.cx, top - hr * 0.15f, head.cz, hr * 0.5f, hr * 0.52f, hr * 0.18f, c(0xFFE2B857), caps = false)
                for (i in 0 until 6) {
                    val a = 2 * PI * i / 6
                    val x = head.cx + (hr * 0.5f * cos(a)).toFloat(); val z = head.cz + (hr * 0.5f * sin(a)).toFloat()
                    b.cylinder(x, top + hr * 0.03f, z, hr * 0.1f, 0f, hr * 0.25f, c(0xFFEFC968), seg = 6)
                }
                b.ellipsoid(head.cx, top - hr * 0.06f, head.cz + hr * 0.52f, hr * 0.08f, hr * 0.08f, hr * 0.05f, c(0xFF16845D), 8, 6)
            }
            "bow_garden" -> {
                val x = head.cx + hr * 0.45f; val y = top - hr * 0.05f; val z = head.cz + hr * 0.2f
                b.ellipsoid(x - hr * 0.18f, y, z, hr * 0.2f, hr * 0.13f, hr * 0.07f, c(0xFF4E9A6E), 10, 6)
                b.ellipsoid(x + hr * 0.18f, y, z, hr * 0.2f, hr * 0.13f, hr * 0.07f, c(0xFF4E9A6E), 10, 6)
                b.ellipsoid(x, y, z + hr * 0.02f, hr * 0.08f, hr * 0.08f, hr * 0.08f, c(0xFFDDB45A), 8, 6)
            }
            "wings_dream" -> {
                val z = body.minZ - hr * 0.05f; val y = body.cy + hr * 0.35f
                b.ellipsoid(body.cx - hr * 0.6f, y, z, hr * 0.62f, hr * 0.32f, hr * 0.06f, c(0xFFF6EEDC), 12, 6)
                b.ellipsoid(body.cx + hr * 0.6f, y, z, hr * 0.62f, hr * 0.32f, hr * 0.06f, c(0xFFF6EEDC), 12, 6)
                b.ellipsoid(body.cx - hr * 0.55f, y - hr * 0.12f, z - hr * 0.02f, hr * 0.45f, hr * 0.16f, hr * 0.05f, c(0xFFEADFB8), 10, 6)
                b.ellipsoid(body.cx + hr * 0.55f, y - hr * 0.12f, z - hr * 0.02f, hr * 0.45f, hr * 0.16f, hr * 0.05f, c(0xFFEADFB8), 10, 6)
            }
            else -> return null
        }
        return b.build()
    }

    /** Vị trí đặt nội thất trong phòng (x, z) theo đơn vị chiều cao nhân vật. */
    val roomSlots = mapOf(
        "bed_mossy" to (-1.25f to -0.9f), "sofa_forest" to (0f to -1.35f), "lamp_warm" to (1.3f to -0.8f),
        "pond_little" to (-1.2f to 0.7f), "tree_apple" to (1.35f to -1.25f), "chest_basic" to (1.15f to 0.75f),
    )

    /** Nội thất, đơn vị chuẩn hoá theo chiều cao [h] của nhân vật, đặt ở (x,z). */
    fun furniture(id: String, h: Float): Model? {
        val (x, z) = roomSlots[id]?.let { it.first * h to it.second * h } ?: return null
        val s = h * 0.5f
        val b = MeshBuilder().part(id)
        when (id) {
            "bed_mossy" -> {
                b.box(x, s * 0.18f, z, s * 1.4f, s * 0.36f, s * 0.9f, c(0xFF7A5A3A))
                b.ellipsoid(x, s * 0.42f, z, s * 0.68f, s * 0.14f, s * 0.42f, c(0xFF6E9E62))
                b.ellipsoid(x - s * 0.45f, s * 0.55f, z, s * 0.18f, s * 0.1f, s * 0.3f, c(0xFFF4EBDD))
            }
            "sofa_forest" -> {
                b.box(x, s * 0.25f, z, s * 1.6f, s * 0.5f, s * 0.7f, c(0xFF1F6E51))
                b.box(x, s * 0.65f, z - s * 0.28f, s * 1.6f, s * 0.6f, s * 0.18f, c(0xFF1A5C44))
                b.box(x - s * 0.82f, s * 0.45f, z, s * 0.18f, s * 0.5f, s * 0.7f, c(0xFF1A5C44))
                b.box(x + s * 0.82f, s * 0.45f, z, s * 0.18f, s * 0.5f, s * 0.7f, c(0xFF1A5C44))
            }
            "lamp_warm" -> {
                b.cylinder(x, 0f, z, s * 0.22f, s * 0.22f, s * 0.05f, c(0xFF6B4E2E))
                b.cylinder(x, s * 0.05f, z, s * 0.04f, s * 0.04f, s * 1.1f, c(0xFF6B4E2E), seg = 8)
                b.cylinder(x, s * 1.05f, z, s * 0.36f, s * 0.2f, s * 0.32f, c(0xFFF6DE97))
            }
            "pond_little" -> {
                b.cylinder(x, 0f, z, s * 0.85f, s * 0.8f, s * 0.04f, c(0xFF8FB9C9), seg = 20)
                for (i in 0 until 7) {
                    val a = 2 * PI * i / 7
                    b.ellipsoid(x + (s * 0.85f * cos(a)).toFloat(), s * 0.05f, z + (s * 0.85f * sin(a)).toFloat(), s * 0.14f, s * 0.08f, s * 0.12f, c(0xFFB8B2A6), 8, 5)
                }
            }
            "tree_apple" -> {
                b.cylinder(x, 0f, z, s * 0.14f, s * 0.11f, s * 1.0f, c(0xFF7A5A3A), seg = 8)
                b.ellipsoid(x, s * 1.35f, z, s * 0.62f, s * 0.52f, s * 0.62f, c(0xFF3E8C5E))
                for (i in 0 until 5) {
                    val a = 2 * PI * i / 5
                    b.ellipsoid(x + (s * 0.5f * cos(a)).toFloat(), s * 1.2f + (i % 2) * s * 0.2f, z + (s * 0.5f * sin(a)).toFloat(), s * 0.08f, s * 0.08f, s * 0.08f, c(0xFFD9675F), 6, 4)
                }
            }
            "chest_basic" -> {
                b.box(x, s * 0.22f, z, s * 0.7f, s * 0.44f, s * 0.48f, c(0xFF8B6A43))
                b.box(x, s * 0.5f, z, s * 0.72f, s * 0.14f, s * 0.5f, c(0xFF6F5233))
                b.box(x, s * 0.36f, z + s * 0.25f, s * 0.14f, s * 0.16f, s * 0.04f, c(0xFFDDB45A))
            }
            else -> return null
        }
        return b.build()
    }
}
