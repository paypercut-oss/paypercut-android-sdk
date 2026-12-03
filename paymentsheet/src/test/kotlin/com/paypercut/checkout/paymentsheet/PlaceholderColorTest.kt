package com.paypercut.checkout.paymentsheet

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaceholderColorTest {

    @Test fun `keeps the text colour and dims it to 45 percent`() {
        val text = Color(0xFF1C2024)
        val placeholder = placeholderColor(text)
        assertEquals(text.red, placeholder.red, 0.001f)
        assertEquals(text.green, placeholder.green, 0.001f)
        assertEquals(text.blue, placeholder.blue, 0.001f)
        assertEquals(0.45f, placeholder.alpha, 0.01f)
    }

    @Test fun `follows a light text colour on a dark sheet`() {
        val text = Color(0xFFDDDDDD)
        assertEquals(text.copy(alpha = 0.45f), placeholderColor(text))
    }

    @Test fun `follows an integrator's text colour`() {
        val custom = Color(0xFF6366F1)
        val placeholder = placeholderColor(custom)
        assertEquals(custom.copy(alpha = 0.45f), placeholder)
        assertNotEquals(custom, placeholder)
    }

    @Test fun `scales a text colour that is already translucent`() {
        assertEquals(0.225f, placeholderColor(Color.Black.copy(alpha = 0.5f)).alpha, 0.01f)
    }
}
