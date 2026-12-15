package com.chitieu.app.life

/**
 * Lớp bản dịch tiếng Việt phía app. Gói v3 để trường "vi" trùng với tiếng Anh cho tên vật phẩm
 * và mô tả nhân vật; app chỉ dùng các bản dịch dưới đây khi "vi" == "en". File JSON không bị sửa.
 */
object Vi {
    private val items = mapOf(
        "outfit_signature_scarf" to "Khăn quàng Wimmi", "hat_scholar" to "Mũ học giả", "hat_explorer" to "Mũ thám hiểm",
        "glasses_round" to "Kính tròn", "scarf_winter" to "Khăn len mùa đông", "backpack_mini" to "Ba lô thám hiểm",
        "crown_legend" to "Vương miện huyền thoại", "bow_garden" to "Nơ vườn xanh", "wings_dream" to "Đôi cánh mộng mơ",
        "bed_mossy" to "Giường rêu êm", "sofa_forest" to "Sofa rừng xanh", "lamp_warm" to "Đèn ấm áp",
        "pond_little" to "Ao vườn nhỏ", "tree_apple" to "Cây táo", "chest_basic" to "Rương phần thưởng",
    )
    private val descriptions = mapOf(
        "pet_wimmi" to "Người dẫn đường thân thiện, ăn mừng mọi thói quen chi tiêu chu đáo.",
        "pet_mimi" to "Người bạn chu đáo, yêu những kế hoạch gọn gàng và khoảnh khắc yên bình.",
        "pet_bunbun" to "Người khích lệ dịu dàng, giúp từng bước nhỏ trở nên ý nghĩa.",
        "pet_bobi" to "Người bạn trung thành, cổ vũ sự bền bỉ và những khởi đầu mới.",
        "pet_pando" to "Người bạn vững vàng, nhắc rằng tiến bộ cần có thời gian.",
        "pet_kiko" to "Nhà thám hiểm thích khám phá mọi góc nhỏ của thế giới WIMM.",
        "pet_lumi" to "Người bạn an yên, khuyến khích suy ngẫm trước mỗi quyết định.",
        "pet_toto" to "Người bạn vui vẻ, ăn mừng việc học hỏi và thích nghi.",
        "pet_pipi" to "Tia nắng nhỏ cho mọi khởi đầu mới.",
        "pet_nori" to "Người lập kế hoạch cẩn thận, vui với tiến bộ đều đặn.",
        "pet_sora" to "Người bạn thông thái của màn đêm, thích nhìn lại hành trình mỗi ngày.",
        "pet_aria" to "Người mơ mộng hiếm có, đại diện cho mục tiêu dài hạn và cột mốc cá nhân.",
    )
    private val evolution = mapOf(
        "Little Friend" to "Bạn nhỏ", "Growing Friend" to "Đang lớn", "Explorer" to "Nhà thám hiểm",
        "Adventurer" to "Nhà phiêu lưu", "Master" to "Bậc thầy", "Legend" to "Huyền thoại",
    )
    private val species = mapOf(
        "fox" to "Cáo", "cat" to "Mèo", "rabbit" to "Thỏ", "dog" to "Cún", "panda" to "Gấu trúc", "red_panda" to "Gấu trúc đỏ",
        "deer" to "Hươu", "otter" to "Rái cá", "chick" to "Gà con", "hedgehog" to "Nhím", "owl" to "Cú", "unicorn" to "Kỳ lân",
    )
    private val rarity = mapOf(
        "common" to "Phổ biến", "uncommon" to "Ít gặp", "rare" to "Hiếm", "epic" to "Sử thi", "legendary" to "Huyền thoại",
    )
    private val expressions = mapOf(
        "happy" to "Vui vẻ", "excited" to "Hào hứng", "proud" to "Tự hào", "curious" to "Tò mò", "surprised" to "Ngạc nhiên",
        "thinking" to "Đang nghĩ", "encouraging" to "Khích lệ", "relaxed" to "Thư thái", "sleepy" to "Buồn ngủ", "affectionate" to "Trìu mến",
    )
    private val categories = mapOf(
        "outfit" to "Trang phục", "hat" to "Mũ", "glasses" to "Kính", "scarf" to "Khăn", "backpack" to "Ba lô",
        "crown" to "Vương miện", "bow" to "Nơ", "special" to "Đặc biệt", "furniture" to "Nội thất", "garden" to "Sân vườn",
        "reward" to "Vật phẩm",
    )
    private val slots = mapOf("head" to "Đầu", "neck" to "Cổ", "body" to "Thân", "back" to "Lưng", "special" to "Đặc biệt", "world" to "Trong phòng")

    private fun pick(t: Text2, fallback: String?) = if (t.vi == t.en || t.vi.isBlank()) fallback ?: t.en else t.vi

    fun itemName(i: ItemDef) = pick(i.name, items[i.id])
    fun description(c: CharacterDef) = pick(c.description, descriptions[c.id])
    fun evolution(name: String) = evolution[name] ?: name
    fun species(s: String) = species[s] ?: s
    fun rarity(r: String) = rarity[r] ?: r
    fun expression(e: String) = expressions[e] ?: e
    fun category(c: String) = categories[c] ?: c
    fun slot(s: String) = slots[s] ?: s
}
