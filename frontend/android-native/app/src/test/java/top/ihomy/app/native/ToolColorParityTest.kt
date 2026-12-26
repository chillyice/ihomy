package top.ihomy.app.nativeclient.features.tools

import androidx.compose.ui.graphics.toArgb
import top.ihomy.app.nativeclient.core.design.parseComposeHexColor
import top.ihomy.app.nativeclient.features.chat.parseChatColorHex
import top.ihomy.app.nativeclient.features.diary.diaryHexColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolColorParityTest {
    @Test
    fun webSwatchesDisplayTheSameSrgbBytesRegardlessOfTheme() {
        assertEquals(0xff4f8cff.toInt(), parseComposeHexColor("#4f8cff")!!.toArgb())
        assertEquals(0xffff0000.toInt(), parseComposeHexColor("#f00")!!.toArgb())
        assertEquals(0xff000000.toInt(), parseComposeHexColor("#000000")!!.toArgb())
        assertEquals(0xff00ff00.toInt(), parseComposeHexColor("00ff00")!!.toArgb())
    }

    @Test
    fun legacyColorsFromChatMindMapAndDiaryKeepTheSameOpacity() {
        val code = "#e0451d80"
        val expected = 0x80e0451d.toInt()
        assertEquals(expected, parseChatColorHex(code)!!.toArgb())
        assertEquals(expected, mmParseColor(code)!!.toArgb())
        assertEquals(expected, diaryHexColor(code).toArgb())
        assertNull(parseComposeHexColor(null))
    }

    @Test
    fun cssAlphaIsLastForShortAndFullHexForms() {
        assertEquals(0x88112233.toInt(), parseComposeHexColor("#1238")!!.toArgb())
        assertEquals(0x804f8cff.toInt(), parseComposeHexColor("#4f8cff80")!!.toArgb())
        for (code in listOf("#4f8cff80", "#abcdef00", "#000000ff", "#ff00ffff")) {
            assertEquals(code, composeColorToHex(parseComposeHexColor(code)!!, withAlpha = true))
        }
        for (bad in listOf("#+4f8cf", "#a", "#abcdz4", "#012345678", "")) {
            assertNull(parseComposeHexColor(bad))
        }
    }
}
