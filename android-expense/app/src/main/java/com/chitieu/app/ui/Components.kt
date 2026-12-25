package com.chitieu.app.ui

import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import com.chitieu.app.t
import com.chitieu.app.tk
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.data.AppSettings
import com.chitieu.app.data.TxType

// ---------------------------------------------------------------- Bề mặt

/** Thẻ trắng bo góc với bóng rất nhẹ (ánh xanh ngọc), viền mảnh. */
@Composable
fun PremiumCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    padding: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Wimm.colors
    Column(
        modifier
            .shadow(10.dp, shape, ambientColor = c.shadow.copy(alpha = 0.05f), spotColor = c.shadow.copy(alpha = 0.10f))
            .clip(shape)
            .background(c.card)
            .border(0.5.dp, c.outline, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Tiêu đề mục + liên kết phụ ("Xem tất cả ›"). */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Wimm.colors.ink, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                "$action  ›",
                style = MaterialTheme.typography.labelLarge,
                color = Wimm.colors.emerald,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(6.dp),
            )
        }
    }
}

/** Biểu tượng tròn có nền nhạt. */
@Composable
fun IconBadge(icon: ImageVector, tint: Color, background: Color, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

// ---------------------------------------------------------------- Thương hiệu

/** Logo WIMM: ô vuông bo góc xanh ngọc với chữ W trắng. */
@Composable
fun WimmLogo(size: Dp = 48.dp) {
    val c = Wimm.colors
    Box(
        Modifier
            .size(size)
            .shadow(6.dp, RoundedCornerShape(size * 0.28f), spotColor = c.shadow.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.linearGradient(listOf(c.forest, c.emeraldDeep))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "W",
            color = Color.White,
            fontSize = (size.value * 0.5f).sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = Inter,
            letterSpacing = (-1).sp,
        )
    }
}

// ---------------------------------------------------------------- Minh hoạ 3D

private val GoldLight = Color(0xFFF6DE97)
private val GoldMid = Color(0xFFDDB45A)
private val GoldDark = Color(0xFFAE8130)
private val GoldEdge = Color(0xFF8E6522)

/**
 * Ví da xanh ngọc với đồng xu vàng, vẽ bằng gradient để có chiều sâu nhẹ.
 * Ký hiệu trên đồng xu là ký hiệu tiền tệ đang chọn.
 */
@Composable
fun WalletIllustration(modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val symbol = AppSettings.currency.symbol
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val u = w / 100f // đơn vị tương đối

        // Bóng đổ mềm dưới ví
        drawOval(
            Brush.radialGradient(
                listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w * 0.58f, h * 0.93f), radius = w * 0.42f,
            ),
            topLeft = Offset(w * 0.16f, h * 0.86f), size = Size(w * 0.84f, h * 0.14f),
        )

        // Đồng xu nhô lên từ trong ví (vẽ trước để thân ví che phần dưới)
        rotate(-18f, pivot = Offset(w * 0.62f, h * 0.24f)) {
            coin(Offset(w * 0.62f, h * 0.24f), 15 * u, 0.55f, measurer, symbol)
        }
        rotate(10f, pivot = Offset(w * 0.78f, h * 0.27f)) {
            coin(Offset(w * 0.78f, h * 0.27f), 12 * u, 0.5f, measurer, symbol)
        }

        // Thân ví
        val bodyTop = h * 0.34f
        val bodyLeft = w * 0.26f
        val bodySize = Size(w * 0.70f, h * 0.56f)
        drawRoundRect(
            Brush.linearGradient(
                listOf(Color(0xFF3E9A75), Color(0xFF1F6E51), Color(0xFF124A37)),
                start = Offset(bodyLeft, bodyTop), end = Offset(bodyLeft + bodySize.width, bodyTop + bodySize.height),
            ),
            topLeft = Offset(bodyLeft, bodyTop), size = bodySize, cornerRadius = CornerRadius(9 * u),
        )
        // Mép trên sáng (cảm giác khối)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), startY = bodyTop, endY = bodyTop + 10 * u),
            topLeft = Offset(bodyLeft, bodyTop), size = Size(bodySize.width, 10 * u), cornerRadius = CornerRadius(9 * u),
        )
        // Đường chỉ khâu
        drawRoundRect(
            Color.White.copy(alpha = 0.18f),
            topLeft = Offset(bodyLeft + 3 * u, bodyTop + 3 * u),
            size = Size(bodySize.width - 6 * u, bodySize.height - 6 * u),
            cornerRadius = CornerRadius(7 * u),
            style = Stroke(width = 0.6f * u, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.2f * u, 1.6f * u))),
        )
        // Nắp gài bên phải
        val flapTop = bodyTop + bodySize.height * 0.32f
        val flapLeft = bodyLeft + bodySize.width * 0.66f
        val flapSize = Size(bodySize.width * 0.40f, bodySize.height * 0.36f)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFF2A7D5D), Color(0xFF155640)), startY = flapTop, endY = flapTop + flapSize.height),
            topLeft = Offset(flapLeft, flapTop), size = flapSize, cornerRadius = CornerRadius(6 * u),
        )
        drawCircle(
            Brush.radialGradient(listOf(GoldLight, GoldMid, GoldDark), center = Offset(flapLeft + 6 * u, flapTop + flapSize.height / 2 - 1 * u), radius = 4 * u),
            radius = 3.2f * u, center = Offset(flapLeft + 6 * u, flapTop + flapSize.height / 2),
        )
        // Chữ W vàng champagne trên thân ví
        val wText = measurer.measure(
            "W",
            TextStyle(
                fontFamily = Inter, fontWeight = FontWeight.ExtraBold, fontSize = (22 * u).toSp(),
                brush = Brush.linearGradient(listOf(GoldLight, GoldMid, GoldDark)),
            ),
        )
        drawText(wText, topLeft = Offset(bodyLeft + bodySize.width * 0.26f, bodyTop + bodySize.height * 0.28f))

        // Chồng xu bên trái
        val stackX = w * 0.20f
        val baseY = h * 0.86f
        for (i in 0 until 4) {
            coinSide(Offset(stackX, baseY - i * 6.2f * u), 15 * u, 0.42f)
        }
        coin(Offset(stackX, baseY - 4 * 6.2f * u), 15 * u, 0.42f, measurer, null)
        // Đồng xu dựng nghiêng phía trước
        rotate(-12f, pivot = Offset(w * 0.38f, h * 0.80f)) {
            coin(Offset(w * 0.38f, h * 0.80f), 12 * u, 0.92f, measurer, symbol)
        }
    }
}

/** Mặt đồng xu (elip theo [tilt] để có phối cảnh) kèm độ dày. */
private fun DrawScope.coin(
    center: Offset, r: Float, tilt: Float,
    measurer: androidx.compose.ui.text.TextMeasurer, symbol: String?,
) {
    val rx = r
    val ry = r * tilt
    val thick = r * 0.16f
    // Độ dày (mép)
    drawOval(GoldEdge, topLeft = Offset(center.x - rx, center.y - ry + thick), size = Size(rx * 2, ry * 2))
    drawRect(GoldEdge, topLeft = Offset(center.x - rx, center.y), size = Size(rx * 2, thick))
    // Mặt
    drawOval(
        Brush.linearGradient(listOf(GoldLight, GoldMid, GoldDark), start = Offset(center.x - rx, center.y - ry), end = Offset(center.x + rx, center.y + ry)),
        topLeft = Offset(center.x - rx, center.y - ry), size = Size(rx * 2, ry * 2),
    )
    // Vành trong
    drawOval(
        GoldDark.copy(alpha = 0.55f),
        topLeft = Offset(center.x - rx * 0.78f, center.y - ry * 0.78f), size = Size(rx * 1.56f, ry * 1.56f),
        style = Stroke(width = r * 0.06f),
    )
    // Ánh sáng
    drawOval(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), center = Offset(center.x - rx * 0.35f, center.y - ry * 0.4f), radius = r * 0.7f),
        topLeft = Offset(center.x - rx, center.y - ry), size = Size(rx * 2, ry * 2),
    )
    if (symbol != null && tilt > 0.5f) {
        val t = measurer.measure(
            symbol,
            TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = (r * 0.85f * tilt).toSp(), color = GoldEdge.copy(alpha = 0.8f)),
        )
        drawText(t, topLeft = Offset(center.x - t.size.width / 2f, center.y - t.size.height / 2f))
    }
}

/** Một lớp xu trong chồng xu (chỉ thấy cạnh). */
private fun DrawScope.coinSide(center: Offset, r: Float, tilt: Float) {
    val ry = r * tilt
    val thick = r * 0.38f
    val p = Path().apply {
        moveTo(center.x - r, center.y)
        lineTo(center.x - r, center.y + thick)
        arcTo(androidx.compose.ui.geometry.Rect(center.x - r, center.y + thick - ry, center.x + r, center.y + thick + ry), 180f, -180f, false)
        lineTo(center.x + r, center.y)
        close()
    }
    drawPath(p, Brush.horizontalGradient(listOf(GoldDark, GoldLight, GoldMid, GoldEdge), startX = center.x - r, endX = center.x + r))
    drawOval(GoldEdge.copy(alpha = 0.6f), topLeft = Offset(center.x - r, center.y - ry), size = Size(r * 2, ry * 2), style = Stroke(r * 0.03f))
}

// ---------------------------------------------------------------- Danh mục (tự nhận biết từ nội dung)

@Immutable
data class Category(val key: String, val icon: ImageVector) {
    val label: String get() = t(key)
}

private class Rule(val category: Category, val type: TxType?, val keys: List<String>)

private val SALARY = Category(tk("Lương & thưởng"), Icons.Filled.BarChart)
private val OTHER_INCOME = Category(tk("Thu khác"), Icons.AutoMirrored.Filled.TrendingUp)
private val OTHER_EXPENSE = Category(tk("Khác"), Icons.Filled.AccountBalanceWallet)

// Từ khoá viết thường, so khớp chuỗi con trên " ghi chú " (có dấu cách hai đầu, nên " bp " chỉ khớp nguyên từ).
// Nhiều ngôn ngữ: Việt, Anh, Nga và một số thương hiệu/ngân hàng quốc tế phổ biến.
private val RULES = listOf(
    // Vay / cho mượn / trả nợ (khoản tạo từ Sổ nợ hoặc tự nhận diện) — đặt đầu để không lẫn với "Chuyển khoản"
    Rule(Category(tk("Vay & trả nợ"), Icons.Filled.Handshake), null, listOf(
        "cho vay", "cho mượn", "cho muon", " vay ", "mượn", "trả nợ", "tra no", " nợ ",
        "lent ", "lend", "loan", "borrow", "repay", "repaid", "paid back", "pay back",
        "долг", "займ", "заём", "одолжил", "занял", "вернул",
    )),
    Rule(SALARY, TxType.INCOME, listOf(
        "lương", "luong", "thưởng", "thuong", "salary", "payroll", "wage", "bonus", "paycheck",
        "зарплат", "аванс", "преми", "gehalt", "lohn", "sueldo", "salario", "nómina", "salaire", "stipendio", "salário",
        "gaji", "maaş", "wynagrodzenie", "給与", "工资", "급여", "เงินเดือน",
    )),
    Rule(Category(tk("Ăn uống"), Icons.Filled.Restaurant), TxType.EXPENSE, listOf(
        "ăn", "cơm", "phở", "bún", "cafe", "café", "cà phê", "coffee", "trà sữa", "nhà hàng", "kfc", "highlands", "starbucks",
        "food", "restaurant", "lunch", "dinner", "breakfast", "mcdonald", "burger", "pizza", "domino", "subway ", "uber eats",
        "doordash", "deliveroo", "just eat", "swiggy", "zomato", "grabfood", "foodpanda", "glovo", "wolt", "ifood", "rappi",
        "обед", "ужин", "завтрак", "кафе", "ресторан", "кофе", "еда", "вкусно", "макдон", "бургер", "шоколадница",
        "restaurante", "comida", "essen", "repas", "makan", "yemek", "餐", "食", "飯", "식당", "อาหาร",
    )),
    Rule(Category(tk("Đi chợ"), Icons.Filled.LocalGroceryStore), TxType.EXPENSE, listOf(
        "chợ", "siêu thị", "winmart", "coopmart", "bách hóa", "bach hoa", "grocery", "groceries", "supermarket",
        "walmart", "tesco", "aldi", "lidl", "carrefour", "sainsbury", "kroger", "costco", "whole foods", "safeway",
        "rewe", "edeka", "kaufland", "biedronka", "żabka", "migros", "mercadona", "big bazaar", "dmart", "indomaret",
        "alfamart", "7-eleven", "familymart", "lawson", "fairprice", "lotus", "big c", "сільпо", "атб",
        "пятерочка", "пятёрочка", "pyaterochka", "магнит", "magnit", "перекрест", "perekrestok", "вкусвилл", "vkusvill",
        "лента", "lenta", "ашан", "auchan", "дикси", "dixy", "продукт", "супермаркет", "spar", "metro c&c",
        "supermercado", "supermarché", "超市", "スーパー", "마트",
    )),
    Rule(Category(tk("Đi lại"), Icons.Filled.DirectionsCar), TxType.EXPENSE, listOf(
        "xăng", "grab", "taxi", "gửi xe", "vé xe", "be ", "xanh sm", "uber", "metro", "bus",
        "lyft", "bolt", "fuel", "petrol", "gasoline", " gas station", "shell", " bp ", "parking", "toll", "train",
        "railway", "airline", "flight", "ola ", "gojek", "careem", "transport", "tfl", "oyster", "deutsche bahn",
        "метро", "такси", "яндекс go", "yandex go", "бензин", "азс", "лукойл", "транспорт", "тройка", "ржд",
        "gasolina", "combustible", "tankstelle", "essence", "carburant", "bensin", "benzin", "加油", "交通", "주유",
    )),
    Rule(Category(tk("Hóa đơn"), Icons.AutoMirrored.Filled.ReceiptLong), TxType.EXPENSE, listOf(
        "hóa đơn", "hoa don", "cước", "internet", "wifi", "netflix", "spotify", "icloud", "youtube",
        "bill", "utility", "utilities", "electric", "water bill", "phone", "mobile", "broadband", "subscription",
        "verizon", "at&t", "t-mobile", "vodafone", "airtel", "jio", "telkomsel", "disney", "prime video",
        "apple.com", "google play", "chatgpt", "openai",
        "связь", "мтс", "mts", "билайн", "beeline", "мегафон", "megafon", "теле2", "tele2", "подписк", "интернет", "автоплат",
        "factura", "rechnung", "facture", "tagihan", "fatura", "账单", "請求", "요금",
    )),
    Rule(Category(tk("Mua sắm"), Icons.Filled.ShoppingCart), TxType.EXPENSE, listOf(
        "mua", "shopee", "lazada", "tiki", "điện thoại", "quần áo", "giày", "ozon", "wildberries", "яндекс маркет",
        "одежд", "покупк", "shop", "store", "market", "dns", "м.видео", "mvideo",
        "amazon", "ebay", "aliexpress", "temu", "shein", "zara", "h&m", "uniqlo", "ikea", "target", "best buy",
        "flipkart", "myntra", "mercado libre", "tokopedia", "trendyol", "allegro", "zalando", "rakuten", "taobao",
        "jd.com", "coupang", "compra", "einkauf", "achat", "belanja", "购物", "買", "쇼핑",
    )),
    Rule(Category(tk("Nhà ở"), Icons.Filled.Home), TxType.EXPENSE, listOf(
        "nhà", "thuê", "tiền điện", "tiền nước", "điện nước", "квартир", "аренд", "жкх", "коммунал", "ипотек",
        " rent", "mortgage", "landlord", "housing", "alquiler", "hipoteca", "miete", "loyer", "aluguel", "sewa", "kira",
        "czynsz", "房租", "家賃", "월세",
    )),
    Rule(Category(tk("Sức khỏe"), Icons.Filled.Favorite), TxType.EXPENSE, listOf(
        "thuốc", "bệnh viện", "khám", "nha khoa", "pharmacy", "аптек", "клиник", "врач", "стоматолог",
        "hospital", "clinic", "doctor", "dental", "dentist", "medical", "health", "cvs", "walgreens", "boots",
        "apotheke", "farmacia", "pharmacie", "apotek", "eczane", "apteka", "药", "薬", "약국", "โรงพยาบาล",
    )),
    Rule(Category(tk("Giải trí"), Icons.Filled.Movie), TxType.EXPENSE, listOf(
        "phim", "cinema", "game", "du lịch", "karaoke", "кино", "игр", "театр", "концерт",
        "movie", "concert", "steam", "playstation", "xbox", "nintendo", "ticket", "hotel", "airbnb", "booking.com",
        "agoda", "travel", "gym", "fitness", "kino", "电影", "映画", "영화",
    )),
    Rule(Category(tk("Rút tiền"), Icons.Filled.Payments), TxType.EXPENSE, listOf(
        "rút", "atm", "выдача", "снятие", "наличн", "cash withdrawal", "withdrawal", "retiro", "bargeld", "retrait",
        "saque", "tarik tunai", "取款", "引出", "출금",
    )),
    Rule(Category(tk("Chuyển khoản"), Icons.Filled.SwapHoriz), null, listOf(
        "chuyển", "chuyen", "перевод", "сбп", "transfer", "zelle", "venmo", "cash app", " upi", "paypal", " wise ",
        "revolut", " pix ", "bizum", "spei", "überweisung", "virement", "transferencia", "transferência", "przelew",
        "havale", "转账", "振込", "송금", "โอน",
    )),
)

/** Đoán danh mục từ nội dung giao dịch để hiển thị biểu tượng và thống kê. */
fun categoryOf(type: TxType, note: String): Category {
    val n = " " + note.lowercase() + " "
    for (r in RULES) {
        if (r.type != null && r.type != type) continue
        if (r.keys.any { it in n }) return r.category
    }
    return if (type == TxType.INCOME) OTHER_INCOME else OTHER_EXPENSE
}

// ---------------------------------------------------------------- Thanh điều hướng dưới

enum class Tab(private val key: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME(tk("Trang chủ"), Icons.Outlined.Home, Icons.Filled.Home),
    STATS(tk("Tổng kết"), Icons.Outlined.BarChart, Icons.Filled.BarChart),
    PET("Wimmi", Icons.Outlined.Pets, Icons.Filled.Pets),
    MISSIONS(tk("Nhiệm vụ"), Icons.Outlined.EmojiEvents, Icons.Filled.EmojiEvents),
    SETTINGS(tk("Cài đặt"), Icons.Outlined.Settings, Icons.Outlined.Settings);

    val label: String get() = t(key)
}

@Composable
fun BottomNav(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier, tabs: List<Tab> = Tab.entries) {
    val c = Wimm.colors
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = c.shadow.copy(alpha = 0.08f), spotColor = c.shadow.copy(alpha = 0.16f))
            .clip(shape)
            .background(c.card)
            .border(0.5.dp, c.outline, shape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        tabs.forEach { t -> NavItem(t, t == selected) { onSelect(t) } }
    }
}

@Composable
private fun RowScope.NavItem(tab: Tab, selected: Boolean, onClick: () -> Unit) {
    val c = Wimm.colors
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) c.emeraldSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            if (selected) tab.selectedIcon else tab.icon,
            contentDescription = tab.label,
            tint = if (selected) c.emerald else c.inkMuted,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            tab.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.emerald else c.inkMuted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

/**
 * Thanh nút Lưu cố định ở đáy màn hình (Scaffold.bottomBar): luôn thấy, không phải vuốt;
 * tự nâng lên trên bàn phím và thanh điều hướng của hệ thống.
 */
@Composable
fun StickySaveBar(
    text: String,
    onClick: () -> Unit,
    container: androidx.compose.ui.graphics.Color = Wimm.colors.emeraldDeep,
    enabled: Boolean = true,
) {
    androidx.compose.material3.Surface(color = Wimm.colors.ivory, shadowElevation = 10.dp) {
        androidx.compose.material3.Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .height(54.dp),
            shape = RoundedCornerShape(18.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = container),
        ) { Text(text, style = MaterialTheme.typography.titleMedium) }
    }
}
