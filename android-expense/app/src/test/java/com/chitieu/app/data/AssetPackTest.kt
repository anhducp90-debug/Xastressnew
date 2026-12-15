package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.life.Catalog
import com.chitieu.app.life.Glb
import com.chitieu.app.life.ItemMeshes
import com.chitieu.app.life.packPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Kiểm tra gói WIMM LIFE: không có đường dẫn hỏng, mọi GLB đọc được, đủ bộ phận. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AssetPackTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val cat = Catalog.get(ctx)

    @Test fun catalogShape() {
        assertEquals(12, cat.characters.size)
        assertEquals("pet_wimmi", cat.defaultCharacterId)
        assertEquals(6, cat.stages.size)
        assertEquals(15, cat.items.size)
        cat.characters.forEach { assertEquals(it.id, 6, it.stageModels.size) }
    }

    @Test fun everyReferencedPathExists() {
        val missing = cat.referencedPaths().filter { p -> runCatching { ctx.assets.open(packPath(p)).close() }.isFailure }
        assertTrue("Thiếu: $missing", missing.isEmpty())
        // 12 × (chân dung + icon + 6 mô hình) + 15 × (mô hình + icon); "thumbnail"/"model_glb" trùng với icon/baby
        assertEquals(126, cat.referencedPaths().size)
    }

    @Test fun everyGlbParsesWithAllParts() {
        cat.characters.forEach { c ->
            c.stageModels.forEach { (stage, path) ->
                val m = Glb.parse(ctx.assets.open(packPath(path)).use { it.readBytes() })
                // Gói v3: cây cảnh chỉ tham chiếu một phần các mesh; app dựng đủ 4 chân, 2 mắt.
                assertEquals("${c.id}/$stage", 4, m.partNames.count { it.startsWith("leg") })
                assertEquals("${c.id}/$stage", 2, m.partNames.count { it == "eye" || it == "eye_1" })
                assertTrue(m.bounds.sizeY > 1f)
            }
        }
        cat.items.forEach { Glb.parse(ctx.assets.open(packPath(it.assetPath)).use { s -> s.readBytes() }) }
    }

    @Test fun stageModelsGrow() {
        val c = cat.character("pet_wimmi")
        val h = c.stages.map { s -> Glb.parse(ctx.assets.open(packPath(c.stageModels.getValue(s.id))).use { it.readBytes() }).bounds.sizeY }
        assertEquals(h.sorted(), h)
    }

    @Test fun everyWearableAndFurnitureHasStandIn() {
        val pet = Glb.parse(ctx.assets.open(packPath(cat.character("pet_wimmi").stageModels.getValue("baby"))).use { it.readBytes() })
        cat.items.filter { it.wearable && it.id != "outfit_signature_scarf" }.forEach { assertTrue(it.id, ItemMeshes.wearable(it.id, pet) != null) }
        cat.items.filter { it.placeable }.forEach { assertTrue(it.id, ItemMeshes.furniture(it.id, pet.bounds.sizeY) != null) }
        assertTrue(pet.partNames.contains("scarf_collar"))
    }

    /** GLB tối giản: 1 tam giác, material đỏ, không có màu theo đỉnh (kiểu mô hình AI thường xuất). */
    @Test fun materialBaseColorIsUsed() {
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"translation":[0,1,0]}],
            "meshes":[{"name":"head","primitives":[{"attributes":{"POSITION":0},"material":0}]}],
            "materials":[{"pbrMetallicRoughness":{"baseColorFactor":[1,0,0,1]}}],
            "buffers":[{"byteLength":36}],"bufferViews":[{"buffer":0,"byteLength":36}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]}]}""".toByteArray()
        val pad = (4 - json.size % 4) % 4
        val jsonChunk = json + ByteArray(pad) { ' '.code.toByte() }
        val bin = java.nio.ByteBuffer.allocate(36).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach { putFloat(it) }
        }.array()
        val out = java.nio.ByteBuffer.allocate(12 + 8 + jsonChunk.size + 8 + bin.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67); out.putInt(2); out.putInt(out.capacity())
        out.putInt(jsonChunk.size); out.putInt(0x4E4F534A); out.put(jsonChunk)
        out.putInt(bin.size); out.putInt(0x004E4942); out.put(bin)
        val m = Glb.parse(out.array())
        assertEquals(1, m.triCount)
        assertEquals(0xFFFF0000.toInt(), m.color[0])
        assertEquals(1f, m.bounds.minY, 1e-6f) // áp dụng translation của node
    }

    /** Vật phẩm thật (gói v4) được gắn theo gốc toạ độ: kính ngang mắt, mũ trên đỉnh đầu. */
    @Test fun realItemsAttachByOrigin() {
        val pet = Glb.parse(ctx.assets.open(packPath(cat.character("pet_wimmi").stageModels.getValue("baby"))).use { it.readBytes() })
        val point = com.chitieu.app.life.MeshBuilder().part("p").apply { box(0f, 0f, 0f, 0.02f, 0.02f, 0.02f, -1) }.build()
        val head = pet.partBounds("head")!!
        val eye = pet.partBounds("eye")!!
        val g = com.chitieu.app.life.attach(point, "head", pet, "glasses").bounds
        assertEquals(eye.cy, g.cy, 1e-3f); assertEquals(head.maxZ, g.cz, 1e-3f)
        val h = com.chitieu.app.life.attach(point, "head", pet, "hat").bounds
        assertEquals(head.maxY, h.cy, 1e-3f)
    }
}
