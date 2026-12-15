package com.chitieu.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chitieu.app.R

/*
 * WIMM design system — "Quiet Luxury × Premium Fintech".
 * Deep Emerald / Forest Green là màu thương hiệu, Soft Ivory làm nền,
 * Champagne Gold cho điểm nhấn tài sản, Muted Coral cho khoản chi.
 */

@Immutable
data class WimmColors(
    val emeraldDeep: Color,      // nền thẻ số dư, nút chính
    val forest: Color,           // điểm cuối gradient
    val emerald: Color,          // màu thương hiệu cho chữ/biểu tượng
    val emeraldSoft: Color,      // nền nhạt của mục được chọn, icon thu
    val ivory: Color,            // nền màn hình
    val card: Color,             // nền thẻ
    val outline: Color,          // viền mảnh
    val ink: Color,              // chữ chính
    val inkMuted: Color,         // chữ phụ
    val gold: Color,             // champagne gold
    val goldDeep: Color,         // chữ trên nền vàng nhạt
    val goldSoft: Color,         // nền nút Quyết toán
    val income: Color,           // chữ số tiền thu
    val expense: Color,          // chữ số tiền chi (coral trầm)
    val expenseSoft: Color,      // nền nút Chi / icon chi
    val onHero: Color,           // chữ trên thẻ xanh
    val onHeroMuted: Color,
    val chartIncome: Color,      // màu biểu đồ (đã kiểm tra cho người mù màu)
    val chartExpense: Color,
    val shadow: Color,
)

val LightWimm = WimmColors(
    emeraldDeep = Color(0xFF0E4A37),
    forest = Color(0xFF1C6B50),
    emerald = Color(0xFF17694C),
    emeraldSoft = Color(0xFFE2EFE8),
    ivory = Color(0xFFF7F5EF),
    card = Color(0xFFFFFFFF),
    outline = Color(0xFFE9E5DB),
    ink = Color(0xFF14231D),
    inkMuted = Color(0xFF66716B),
    gold = Color(0xFFC9A45C),
    goldDeep = Color(0xFF7A5C22),
    goldSoft = Color(0xFFF6EEDC),
    income = Color(0xFF17734F),
    expense = Color(0xFFC4544C),
    expenseSoft = Color(0xFFFBE7E3),
    onHero = Color(0xFFFFFFFF),
    onHeroMuted = Color(0xCCE8F2EC),
    chartIncome = Color(0xFF087449),
    chartExpense = Color(0xFFE6837A),
    shadow = Color(0xFF0E4A37),
)

val DarkWimm = WimmColors(
    emeraldDeep = Color(0xFF0D3F30),
    forest = Color(0xFF155A43),
    emerald = Color(0xFF7CCBA6),
    emeraldSoft = Color(0xFF1E3229),
    ivory = Color(0xFF0E1512),
    card = Color(0xFF17201C),
    outline = Color(0xFF2A3530),
    ink = Color(0xFFF1EEE6),
    inkMuted = Color(0xFFA3ADA7),
    gold = Color(0xFFD7B672),
    goldDeep = Color(0xFFE6CB92),
    goldSoft = Color(0xFF332B1C),
    income = Color(0xFF7CCBA6),
    expense = Color(0xFFEE9389),
    expenseSoft = Color(0xFF3A2422),
    onHero = Color(0xFFFFFFFF),
    onHeroMuted = Color(0xCCD6E6DD),
    chartIncome = Color(0xFF49B388),
    chartExpense = Color(0xFFB8524A),
    shadow = Color(0xFF000000),
)

val LocalWimm = staticCompositionLocalOf { LightWimm }

/** Truy cập nhanh bảng màu WIMM: `Wimm.colors.emerald`. */
object Wimm {
    val colors: WimmColors
        @Composable @ReadOnlyComposable get() = LocalWimm.current
}

val IncomeColor: Color @Composable @ReadOnlyComposable get() = Wimm.colors.income
val ExpenseColor: Color @Composable @ReadOnlyComposable get() = Wimm.colors.expense

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700), inter(800))

/** Kiểu chữ cho số tiền: chữ số đều độ rộng (tabular) để các con số thẳng hàng, dễ đọc. */
val MoneyStyle = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum", letterSpacing = (-0.2).sp)

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.inter(weight: FontWeight? = null, tracking: Float? = null) = copy(
        fontFamily = Inter,
        fontWeight = weight ?: fontWeight,
        letterSpacing = tracking?.sp ?: letterSpacing,
    )
    return Typography(
        displayLarge = base.displayLarge.inter(FontWeight.Bold, -1f),
        displayMedium = base.displayMedium.inter(FontWeight.Bold, -0.8f),
        displaySmall = base.displaySmall.inter(FontWeight.Bold, -0.6f),
        headlineLarge = base.headlineLarge.inter(FontWeight.Bold, -0.6f),
        headlineMedium = base.headlineMedium.inter(FontWeight.Bold, -0.4f),
        headlineSmall = base.headlineSmall.inter(FontWeight.SemiBold, -0.3f),
        titleLarge = base.titleLarge.inter(FontWeight.SemiBold, -0.2f),
        titleMedium = base.titleMedium.inter(FontWeight.SemiBold, -0.1f),
        titleSmall = base.titleSmall.inter(FontWeight.SemiBold, 0f),
        bodyLarge = base.bodyLarge.inter(tracking = 0f),
        bodyMedium = base.bodyMedium.inter(tracking = 0f),
        bodySmall = base.bodySmall.inter(tracking = 0f),
        labelLarge = base.labelLarge.inter(FontWeight.SemiBold, 0f),
        labelMedium = base.labelMedium.inter(FontWeight.Medium, 0f),
        labelSmall = base.labelSmall.inter(FontWeight.Medium, 0.2f),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val w = if (dark) DarkWimm else LightWimm
    val scheme = if (dark) {
        darkColorScheme(
            primary = w.emerald, onPrimary = Color(0xFF00281A),
            primaryContainer = w.emeraldDeep, onPrimaryContainer = Color(0xFFCDEBDD),
            secondary = w.gold, onSecondary = Color(0xFF2B2000),
            secondaryContainer = w.emeraldSoft, onSecondaryContainer = w.ink,
            tertiary = w.gold,
            background = w.ivory, onBackground = w.ink,
            surface = w.ivory, onSurface = w.ink,
            surfaceVariant = w.emeraldSoft, onSurfaceVariant = w.inkMuted,
            surfaceContainerLowest = w.card, surfaceContainerLow = w.card, surfaceContainer = w.card,
            surfaceContainerHigh = w.card, surfaceContainerHighest = Color(0xFF222C27),
            outline = Color(0xFF4A5650), outlineVariant = w.outline,
            error = w.expense,
        )
    } else {
        lightColorScheme(
            primary = w.emeraldDeep, onPrimary = Color.White,
            primaryContainer = w.emeraldSoft, onPrimaryContainer = w.emeraldDeep,
            secondary = w.gold, onSecondary = Color.White,
            secondaryContainer = w.emeraldSoft, onSecondaryContainer = w.emeraldDeep,
            tertiary = w.gold,
            background = w.ivory, onBackground = w.ink,
            surface = w.ivory, onSurface = w.ink,
            surfaceVariant = Color(0xFFEFEBE2), onSurfaceVariant = w.inkMuted,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
            surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFF1EEE6),
            outline = Color(0xFFCFC9BC), outlineVariant = w.outline,
            error = w.expense,
        )
    }
    CompositionLocalProvider(LocalWimm provides w) {
        MaterialTheme(colorScheme = scheme, typography = typography(), shapes = shapes, content = content)
    }
}
