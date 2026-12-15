package com.chitieu.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val IncomeColor = Color(0xFF1E8E5A)
val ExpenseColor = Color(0xFFD1453B)

private val Light = lightColorScheme(
    primary = Color(0xFF1B6E4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBDD),
    onPrimaryContainer = Color(0xFF002114),
    secondary = Color(0xFF4D6357),
    secondaryContainer = Color(0xFFD3E8DC),
    onSecondaryContainer = Color(0xFF0B2016),
    background = Color(0xFFF6F8F6),
    surface = Color(0xFFF6F8F6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8AD5B0),
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF005237),
    onPrimaryContainer = Color(0xFFA6F2CB),
    secondaryContainer = Color(0xFF344B3F),
    onSecondaryContainer = Color(0xFFD0E8DA),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
