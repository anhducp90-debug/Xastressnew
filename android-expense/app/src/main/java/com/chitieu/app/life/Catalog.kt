package com.chitieu.app.life

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/*
 * Đọc gói WIMM LIFE (app/src/main/assets/wimm_life) — giữ nguyên ID, tên file và cấu trúc JSON của gói.
 * Đường dẫn asset trong catalog ("assets/characters/…") là tương đối với thư mục gốc của gói.
 */

const val PACK_ROOT = "wimm_life"

fun packPath(relative: String) = "$PACK_ROOT/$relative"

data class Text2(val en: String, val vi: String) {
    fun get(): String = vi.ifBlank { en }
}

data class StageDef(val id: String, val minLevel: Int, val maxLevel: Int, val scale: Float, val evolutionName: String)

sealed interface Unlock {
    data object Starter : Unlock
    data class MissionClaimed(val missionId: String) : Unlock
    data class PlayerLevel(val level: Int) : Unlock
    data class AchievementCount(val count: Int) : Unlock
    data class Unknown(val raw: String) : Unlock
}

data class CharacterDef(
    val id: String,
    val slug: String,
    val name: Text2,
    val species: String,
    val rarity: String,
    val description: Text2,
    val personality: List<String>,
    val primaryColor: Long,
    val accentColor: Long,
    val unlock: Unlock,
    val isDefault: Boolean,
    val stages: List<StageDef>,
    val xpMultiplier: Double,
    val expressions: List<String>,
    val portrait: String,
    val icon: String,
    val stageModels: Map<String, String>,
    val supportedSlots: List<String>,
    val defaultEquipment: List<String>,
    val assetStatus: String,
    /** Màu phụ (bụng, mõm) — dùng cho bản 2D vẽ bằng vector. */
    val secondaryHex: String? = null,
) {
    fun stageFor(level: Int): StageDef = stages.lastOrNull { level >= it.minLevel } ?: stages.first()
}

data class ItemDef(
    val id: String,
    val name: Text2,
    val category: String,
    val rarity: String,
    val price: Int,
    val unlockLevel: Int,
    val slot: String,
    val assetPath: String,
    val iconPath: String,
    val assetStatus: String,
) {
    val wearable: Boolean get() = slot in setOf("head", "neck", "body", "back", "special")
    val placeable: Boolean get() = slot == "world"
    /** Gói v3 ghi "export_required": mô hình hiện chỉ là khối giữ chỗ. */
    val hasRealModel: Boolean get() = assetStatus != "export_required"
}

data class MissionDefJ(
    val id: String,
    val title: Text2,
    val cadence: String,
    val event: String,
    val conditionType: String,
    val count: Int,
    val value: Int,
    val xp: Int,
    val gem: Int,
)

data class AnimClip(
    val id: String,
    val loop: Boolean,
    val duration: Float,
    val trigger: String,
    val yBob: Float,
    val yOffset: Float,
    val rotZDeg: Float,
    val swayDeg: Float,
    val scalePeak: Float,
    val cycle: String,
)

data class Economy(val maxLevel: Int, val xpToNext: List<Int>, val dailyXpCap: Int, val dailyGemCap: Int)

class Catalog(
    val defaultCharacterId: String,
    val stages: List<StageDef>,
    val characters: List<CharacterDef>,
    val items: List<ItemDef>,
    val missions: List<MissionDefJ>,
    val clips: Map<String, AnimClip>,
    val expressionsAll: List<String>,
    val economy: Economy,
) {
    fun character(id: String) = characters.firstOrNull { it.id == id } ?: characters.first { it.id == defaultCharacterId }
    fun item(id: String) = items.firstOrNull { it.id == id }

    /** Tất cả đường dẫn file mà catalog tham chiếu (để kiểm tra tồn tại). */
    fun referencedPaths(): List<String> =
        characters.flatMap { listOf(it.portrait, it.icon) + it.stageModels.values } + items.flatMap { listOf(it.assetPath, it.iconPath) }

    companion object {
        @Volatile private var cached: Catalog? = null

        fun get(context: Context): Catalog = cached ?: synchronized(this) {
            cached ?: load(context).also { cached = it }
        }

        private fun read(context: Context, rel: String): JSONObject =
            JSONObject(context.assets.open(packPath(rel)).bufferedReader().use { it.readText() })

        fun load(context: Context): Catalog {
            val ch = read(context, "data/characters.json")
            val it = read(context, "data/items.json")
            val ms = read(context, "data/missions.json")
            val an = read(context, "data/animations.json")
            val ec = read(context, "data/economy.json")
            return parse(ch, it, ms, an, ec)
        }

        private fun t(o: JSONObject?): Text2 = Text2(o?.optString("en").orEmpty(), o?.optString("vi").orEmpty())
        private fun JSONArray.strings() = (0 until length()).map { getString(it) }
        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        private fun color(s: String?): Long = s?.removePrefix("#")?.toLongOrNull(16)?.let { 0xFF000000 or it } ?: 0xFF16845D

        private fun stage(o: JSONObject) = StageDef(
            o.getString("id"), o.getInt("min_level"), o.getInt("max_level"),
            o.getDouble("scale").toFloat(), o.optString("evolution_name", o.getString("id")),
        )

        fun parse(ch: JSONObject, it: JSONObject, ms: JSONObject, an: JSONObject, ec: JSONObject): Catalog {
            val chars = ch.getJSONArray("characters").objects().map { c ->
                val unlock = c.getJSONObject("unlock")
                val cond = unlock.getJSONObject("condition")
                val u = when (cond.getString("type")) {
                    "starter" -> Unlock.Starter
                    "mission_claimed" -> Unlock.MissionClaimed(cond.getString("mission_id"))
                    "player_level" -> Unlock.PlayerLevel(cond.getInt("value"))
                    "achievement_count" -> Unlock.AchievementCount(cond.getInt("value"))
                    else -> Unlock.Unknown(cond.toString())
                }
                val assets = c.getJSONObject("assets")
                val sm = assets.getJSONObject("stage_models")
                val pal = c.optJSONObject("palette")
                CharacterDef(
                    id = c.getString("id"), slug = c.getString("slug"), name = t(c.optJSONObject("display_name")),
                    species = c.getString("species"), rarity = c.getString("rarity"), description = t(c.optJSONObject("description")),
                    personality = c.optJSONArray("personality_tags")?.strings() ?: emptyList(),
                    primaryColor = color(pal?.optString("primary")), accentColor = color(pal?.optString("accent")),
                    secondaryHex = pal?.optString("secondary")?.takeIf { it.isNotBlank() },
                    unlock = u, isDefault = unlock.optBoolean("is_default"),
                    stages = c.getJSONObject("progression").getJSONArray("stages").objects().map(::stage),
                    xpMultiplier = c.getJSONObject("progression").optDouble("xp_multiplier", 1.0),
                    expressions = c.optJSONArray("expressions")?.strings() ?: emptyList(),
                    portrait = assets.getString("portrait"), icon = assets.getString("icon"),
                    stageModels = sm.keys().asSequence().associateWith { k -> sm.getString(k) },
                    supportedSlots = c.optJSONArray("supported_slots")?.strings() ?: emptyList(),
                    defaultEquipment = c.optJSONArray("default_equipment")?.strings() ?: emptyList(),
                    assetStatus = c.optString("asset_status"),
                )
            }
            val items = it.getJSONArray("items").objects().map { x ->
                ItemDef(
                    id = x.getString("id"), name = t(x.optJSONObject("name")), category = x.getString("category"),
                    rarity = x.getString("rarity"), price = x.getJSONObject("price").getInt("amount"),
                    unlockLevel = x.optJSONObject("unlock")?.optInt("player_level", 1) ?: 1,
                    slot = x.getString("equip_slot"), assetPath = x.getString("asset_path"), iconPath = x.getString("icon_path"),
                    assetStatus = x.optString("asset_status"),
                )
            }
            val missions = ms.getJSONArray("missions").objects().map { m ->
                val cond = m.getJSONObject("condition")
                MissionDefJ(
                    id = m.getString("id"), title = t(m.optJSONObject("title")), cadence = m.getString("cadence"),
                    event = m.getString("event"), conditionType = cond.getString("type"),
                    count = cond.optInt("count", 1), value = cond.optInt("value", 0),
                    xp = m.getJSONObject("reward").optInt("xp"), gem = m.getJSONObject("reward").optInt("gem"),
                )
            }
            val clips = an.getJSONArray("clips").objects().associate { c ->
                val r = c.optJSONObject("recipe") ?: JSONObject()
                c.getString("id") to AnimClip(
                    id = c.getString("id"), loop = c.optBoolean("loop"), duration = c.optDouble("duration_seconds", 1.0).toFloat(),
                    trigger = c.optString("trigger"),
                    yBob = r.optDouble("y_bob_meters", 0.0).toFloat(), yOffset = r.optDouble("y_offset_meters", 0.0).toFloat(),
                    rotZDeg = r.optDouble("rotation_z_degrees", 0.0).toFloat(), swayDeg = r.optDouble("body_sway_degrees", 0.0).toFloat(),
                    scalePeak = r.optDouble("scale_peak", 1.0).toFloat(), cycle = r.optString("cycle", "sin"),
                )
            }
            val curve = ec.getJSONObject("level_curve")
            val cap = ec.optJSONObject("daily_reward_soft_cap")
            return Catalog(
                defaultCharacterId = ch.getString("default_character_id"),
                stages = ch.getJSONArray("stage_definitions").objects().map(::stage),
                characters = chars, items = items, missions = missions, clips = clips,
                expressionsAll = an.optJSONArray("expression_blendshapes")?.strings() ?: emptyList(),
                economy = Economy(
                    maxLevel = curve.getInt("max_level"),
                    xpToNext = curve.getJSONArray("xp_required_for_next_level").let { a -> (0 until a.length()).map { a.getInt(it) } },
                    dailyXpCap = cap?.optInt("xp", Int.MAX_VALUE) ?: Int.MAX_VALUE,
                    dailyGemCap = cap?.optInt("gem", Int.MAX_VALUE) ?: Int.MAX_VALUE,
                ),
            )
        }
    }
}
