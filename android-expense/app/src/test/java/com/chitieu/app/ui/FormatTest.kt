package com.chitieu.app.ui

import androidx.compose.ui.text.AnnotatedString
import com.chitieu.app.data.CURRENCIES
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private val vnd = CURRENCIES.first { it.code == "VND" }
    private val usd = CURRENCIES.first { it.code == "USD" }
    private val eur = CURRENCIES.first { it.code == "EUR" }

    @Test fun moneyFormats() {
        assertEquals("1.234.567 đ", money(1_234_567_00, vnd))
        assertEquals("-300.000 đ", money(-300_000_00, vnd))
        assertEquals("$1,234.50", money(1_234_50, usd))
        assertEquals("1.234,05 €", money(1_234_05, eur))
        assertEquals("$12", money(12_00, usd))
        val rub = CURRENCIES.first { it.code == "RUB" }
        assertEquals("12\u00A0345,67 ₽", money(12_345_67, rub))
    }

    @Test fun amountInput() {
        assertEquals("15000", cleanAmountInput("015.000", vnd))
        assertEquals("12.5", cleanAmountInput("12.5", usd))
        assertEquals("12.34", cleanAmountInput("12,345", eur))
        assertEquals(1_250L, amountToMinor("12.5"))
        assertEquals(15_000_00L, amountToMinor("15000"))
        assertEquals("12.50", minorToAmount(1_250, usd))
        assertEquals("15000", minorToAmount(15_000_00, vnd))
    }

    @Test fun inputDisplay() {
        val t = AmountTransformation(usd).filter(AnnotatedString("1234567.8"))
        assertEquals("1,234,567.8", t.text.text)
        assertEquals(t.text.length, t.offsetMapping.originalToTransformed(9))
        assertEquals(9, t.offsetMapping.transformedToOriginal(t.text.length))
    }
}
