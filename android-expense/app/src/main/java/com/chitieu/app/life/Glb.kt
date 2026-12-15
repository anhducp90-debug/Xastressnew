package com.chitieu.app.life

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Hộp bao (axis-aligned). */
data class Bounds(val minX: Float, val minY: Float, val minZ: Float, val maxX: Float, val maxY: Float, val maxZ: Float) {
    val cx get() = (minX + maxX) / 2
    val cy get() = (minY + maxY) / 2
    val cz get() = (minZ + maxZ) / 2
    val sizeY get() = maxY - minY
    fun union(o: Bounds) = Bounds(minOf(minX, o.minX), minOf(minY, o.minY), minOf(minZ, o.minZ), maxOf(maxX, o.maxX), maxOf(maxY, o.maxY), maxOf(maxZ, o.maxZ))
}

/**
 * Mô hình tam giác đơn giản: [pos] = 9 float mỗi tam giác (3 đỉnh), [color] = 1 màu ARGB mỗi tam giác,
 * [part] = chỉ số phần (mesh) của mỗi tam giác, [partNames] = tên phần (để ẩn/hiện và tìm điểm gắn).
 */
class Model(val pos: FloatArray, val color: IntArray, val part: IntArray, val partNames: List<String>) {
    val triCount get() = color.size
    val bounds: Bounds = boundsOf { true }
    fun partBounds(name: String): Bounds? {
        val ids = partNames.indices.filter { partNames[it] == name }.toSet()
        if (ids.isEmpty()) return null
        return boundsOf { part[it] in ids }
    }
    private fun boundsOf(pred: (Int) -> Boolean): Bounds {
        var b = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (t in 0 until triCount) if (pred(t)) for (v in 0 until 3) for (k in 0 until 3) {
            val x = pos[t * 9 + v * 3 + k]
            if (x < b[k]) b[k] = x
            if (x > b[k + 3]) b[k + 3] = x
        }
        if (b[0] > b[3]) b = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f)
        return Bounds(b[0], b[1], b[2], b[3], b[4], b[5])
    }
}

class GlbException(msg: String) : Exception(msg)

/** Bộ đọc GLB (glTF 2.0 nhị phân) tối giản: tam giác, POSITION, COLOR_0, chỉ số, biến đổi node. */
object Glb {
    fun parse(bytes: ByteArray): Model {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 20 || bb.getInt(0) != 0x46546C67) throw GlbException("Không phải file GLB")
        if (bb.getInt(4) != 2) throw GlbException("Chỉ hỗ trợ glTF 2.0")
        val jsonLen = bb.getInt(12)
        if (bb.getInt(16) != 0x4E4F534A) throw GlbException("Thiếu JSON chunk")
        val json = JSONObject(String(bytes, 20, jsonLen, Charsets.UTF_8))
        var binStart = -1
        val o = 20 + jsonLen
        if (o + 8 <= bytes.size && bb.getInt(o + 4) == 0x004E4942) binStart = o + 8
        if (binStart < 0) throw GlbException("Thiếu BIN chunk")

        val accessors = json.getJSONArray("accessors")
        val views = json.getJSONArray("bufferViews")
        val meshes = json.getJSONArray("meshes")
        val nodes = json.optJSONArray("nodes") ?: JSONArray()
        val materials = json.optJSONArray("materials") ?: JSONArray()
        /** Màu nền của material (pbrMetallicRoughness.baseColorFactor), dùng khi không có màu theo đỉnh. */
        fun baseColor(prim: JSONObject): FloatArray? {
            val m = materials.optJSONObject(prim.optInt("material", -1)) ?: return null
            val f = m.optJSONObject("pbrMetallicRoughness")?.optJSONArray("baseColorFactor") ?: return floatArrayOf(1f, 1f, 1f)
            return floatArrayOf(f.getDouble(0).toFloat(), f.getDouble(1).toFloat(), f.getDouble(2).toFloat())
        }

        val pos = ArrayList<Float>()
        val col = ArrayList<Int>()
        val part = ArrayList<Int>()
        val names = ArrayList<String>()

        fun readAccessor(i: Int): Pair<FloatArray, Int> {
            val a = accessors.getJSONObject(i)
            val v = views.getJSONObject(a.getInt("bufferView"))
            val comps = when (a.getString("type")) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; else -> throw GlbException("Kiểu accessor lạ") }
            val count = a.getInt("count")
            val ct = a.getInt("componentType")
            val size = when (ct) { 5126, 5125 -> 4; 5123, 5122 -> 2; else -> 1 }
            val stride = v.optInt("byteStride", 0).takeIf { it > 0 } ?: (size * comps)
            val base = binStart + v.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
            val norm = a.optBoolean("normalized", false)
            val out = FloatArray(count * comps)
            for (e in 0 until count) for (c in 0 until comps) {
                val p = base + e * stride + c * size
                out[e * comps + c] = when (ct) {
                    5126 -> bb.getFloat(p)
                    5125 -> (bb.getInt(p).toLong() and 0xFFFFFFFFL).toFloat()
                    5123 -> (bb.getShort(p).toInt() and 0xFFFF).let { if (norm) it / 65535f else it.toFloat() }
                    5122 -> bb.getShort(p).toFloat()
                    5121 -> (bytes[p].toInt() and 0xFF).let { if (norm) it / 255f else it.toFloat() }
                    else -> bytes[p].toFloat()
                }
            }
            return out to comps
        }

        fun addMesh(meshIndex: Int, m: FloatArray?) {
            val mesh = meshes.getJSONObject(meshIndex)
            val partId = names.size
            names += mesh.optString("name", "mesh$meshIndex")
            val prims = mesh.getJSONArray("primitives")
            for (pi in 0 until prims.length()) {
                val prim = prims.getJSONObject(pi)
                if (prim.optInt("mode", 4) != 4) continue
                val attrs = prim.getJSONObject("attributes")
                val (p, _) = readAccessor(attrs.getInt("POSITION"))
                val (c, cc) = if (attrs.has("COLOR_0")) readAccessor(attrs.getInt("COLOR_0")) else (null to 0)
                val base = baseColor(prim)
                val n = p.size / 3
                val idx: IntArray = if (prim.has("indices")) readAccessor(prim.getInt("indices")).first.let { f -> IntArray(f.size) { f[it].toInt() } }
                else IntArray(n) { it }
                var t = 0
                while (t + 2 < idx.size) {
                    var r = 0f; var g = 0f; var b = 0f
                    for (k in 0 until 3) {
                        val vi = idx[t + k]
                        var x = p[vi * 3]; var y = p[vi * 3 + 1]; var z = p[vi * 3 + 2]
                        if (m != null) {
                            val nx = m[0] * x + m[4] * y + m[8] * z + m[12]
                            val ny = m[1] * x + m[5] * y + m[9] * z + m[13]
                            val nz = m[2] * x + m[6] * y + m[10] * z + m[14]
                            x = nx; y = ny; z = nz
                        }
                        pos += x; pos += y; pos += z
                        if (c != null) { r += c[vi * cc]; g += c[vi * cc + 1]; b += c[vi * cc + 2] }
                    }
                    // glTF: màu = COLOR_0 × baseColorFactor (mặc định 1). Không có cả hai -> xám nhạt.
                    val f = base ?: floatArrayOf(1f, 1f, 1f)
                    col += when {
                        c != null -> argb(r / 3 * f[0], g / 3 * f[1], b / 3 * f[2])
                        base != null -> argb(f[0], f[1], f[2])
                        else -> 0xFFC8C8C8.toInt()
                    }
                    part += partId
                    t += 3
                }
            }
        }

        // 1) Duyệt cây cảnh chuẩn glTF
        val referenced = HashSet<Int>()
        fun visit(ni: Int, parent: FloatArray?) {
            val n = nodes.getJSONObject(ni)
            val local = nodeMatrix(n)
            val world = if (parent == null) local else if (local == null) parent else mul(parent, local)
            if (n.has("mesh")) { referenced += n.getInt("mesh"); addMesh(n.getInt("mesh"), world) }
            n.optJSONArray("children")?.let { ch -> for (i in 0 until ch.length()) visit(ch.getInt(i), world) }
        }
        val scenes = json.optJSONArray("scenes")
        val roots = scenes?.optJSONObject(json.optInt("scene", 0))?.optJSONArray("nodes")
        if (roots != null) for (i in 0 until roots.length()) visit(roots.getInt(i), null)
        // 2) Khắc phục lỗi gói v3: các mesh (mắt, tai, chân thứ hai…) không được node nào tham chiếu.
        //    Trong gói này mọi node đều là phép biến đổi đơn vị nên các mesh đã ở toạ độ thế giới.
        for (mi in 0 until meshes.length()) if (mi !in referenced) addMesh(mi, null)

        if (col.isEmpty()) throw GlbException("Mô hình không có tam giác")
        return Model(pos.toFloatArray(), col.toIntArray(), part.toIntArray(), names)
    }

    private fun argb(r: Float, g: Float, b: Float): Int {
        fun c(v: Float) = (v.coerceIn(0f, 1f) * 255 + 0.5f).toInt()
        return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    /** Ma trận cột 4x4 của node (null = đơn vị). */
    private fun nodeMatrix(n: JSONObject): FloatArray? {
        n.optJSONArray("matrix")?.let { m -> return FloatArray(16) { m.getDouble(it).toFloat() } }
        val t = n.optJSONArray("translation"); val r = n.optJSONArray("rotation"); val s = n.optJSONArray("scale")
        if (t == null && r == null && s == null) return null
        val tx = t?.getDouble(0)?.toFloat() ?: 0f; val ty = t?.getDouble(1)?.toFloat() ?: 0f; val tz = t?.getDouble(2)?.toFloat() ?: 0f
        val qx = r?.getDouble(0)?.toFloat() ?: 0f; val qy = r?.getDouble(1)?.toFloat() ?: 0f
        val qz = r?.getDouble(2)?.toFloat() ?: 0f; val qw = r?.getDouble(3)?.toFloat() ?: 1f
        val sx = s?.getDouble(0)?.toFloat() ?: 1f; val sy = s?.getDouble(1)?.toFloat() ?: 1f; val sz = s?.getDouble(2)?.toFloat() ?: 1f
        return floatArrayOf(
            (1 - 2 * (qy * qy + qz * qz)) * sx, (2 * (qx * qy + qz * qw)) * sx, (2 * (qx * qz - qy * qw)) * sx, 0f,
            (2 * (qx * qy - qz * qw)) * sy, (1 - 2 * (qx * qx + qz * qz)) * sy, (2 * (qy * qz + qx * qw)) * sy, 0f,
            (2 * (qx * qz + qy * qw)) * sz, (2 * (qy * qz - qx * qw)) * sz, (1 - 2 * (qx * qx + qy * qy)) * sz, 0f,
            tx, ty, tz, 1f,
        )
    }

    private fun mul(a: FloatArray, b: FloatArray) = FloatArray(16) { i ->
        val col = i / 4; val row = i % 4
        (0 until 4).sumOf { k -> (a[k * 4 + row] * b[col * 4 + k]).toDouble() }.toFloat()
    }
}
