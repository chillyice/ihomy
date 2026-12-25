package top.ihomy.app.nativeclient.core.theme

import androidx.compose.ui.graphics.Color

data class ThemeOption(val id: String, val label: String)

/**
 * ihomy 三主题 × 晨暮两档色板,移植自 main.css 的 --color-* / --leaf-* 与 iOS 原生工程。
 */
data class Palette(
    val id: String,
    val isDark: Boolean,
    val bg: Color,
    val bg2: Color,
    val card: Color,
    val card2: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val brand: Color,
    val brandText: Color,
    val danger: Color,
    val warning: Color,
    val green: Color,
    val border: Color,
    val leaf: Color,
    val leafInk: Color,
    val leafWash: Color,
)

object ThemePalettes {
    const val WARM = "warm"
    const val GUANGCHEN = "guangchen"
    const val LIQUID = "liquid"
    const val DAWN = "dawn"
    const val DUSK = "dusk"

    val themes: List<ThemeOption> = listOf(
        ThemeOption(WARM, "暖居"),
        ThemeOption(GUANGCHEN, "光尘"),
        ThemeOption(LIQUID, "流动玻璃"),
    )

    fun isValidTheme(id: String): Boolean = themes.any { it.id == id }

    fun palette(theme: String, mode: String): Palette {
        val dark = mode == DUSK
        return when (theme) {
            GUANGCHEN -> if (dark) guangchenDusk else guangchenDawn
            LIQUID -> if (dark) liquidDusk else liquidDawn
            else -> if (dark) warmDusk else warmDawn
        }
    }

    val warmDawn = Palette(
        id = WARM,
        isDark = false,
        bg = Color(0xFFF1E7D6),
        bg2 = Color(0xFFE4D5BF),
        card = Color(0xFFFBF3E4),
        card2 = Color(0xFFEBDCC6),
        text = Color(0xFF4A3A2B),
        text2 = Color(0xFF867660),
        text3 = Color(0xFF8A7A64),
        brand = Color(0xFF866448),
        brandText = Color(0xFFFBF3E4),
        danger = Color(0xFFB4544C),
        warning = Color(0xFF96681A),
        green = Color(0xFF7C8B6C),
        border = Color(0x248A6A4E),
        leaf = Color(0xFF6D7F40),
        leafInk = Color(0xFF50622F),
        leafWash = Color(0x1F6D7F40),
    )

    val warmDusk = Palette(
        id = WARM,
        isDark = true,
        bg = Color(0xFF241A12),
        bg2 = Color(0xFF2E2217),
        card = Color(0xFF33241A),
        card2 = Color(0xFF3D2C20),
        text = Color(0xFFEFE0C8),
        text2 = Color(0xFFC0A98C),
        text3 = Color(0xFF9A8767),
        brand = Color(0xFFC9A16E),
        brandText = Color(0xFF33241A),
        danger = Color(0xFFE8908A),
        warning = Color(0xFFE0B476),
        green = Color(0xFF8FA080),
        border = Color(0x29C9A16E),
        leaf = Color(0xFFA6B784),
        leafInk = Color(0xFFC1D19E),
        leafWash = Color(0x1FA6B784),
    )

    val guangchenDawn = Palette(
        id = GUANGCHEN,
        isDark = false,
        bg = Color(0xFFEDE4D3),
        bg2 = Color(0xFFE2D5BC),
        card = Color(0xFFFAF6EC),
        card2 = Color(0xFFE8DEC8),
        text = Color(0xFF3A2E22),
        text2 = Color(0xFF7A6B5A),
        text3 = Color(0xFF8A7A64),
        brand = Color(0xFF906244),
        brandText = Color(0xFFFFFFFF),
        danger = Color(0xFFC45656),
        warning = Color(0xFF9C6F1A),
        green = Color(0xFF6F8060),
        border = Color(0x1F3A2E22),
        leaf = Color(0xFF6D7F40),
        leafInk = Color(0xFF50622F),
        leafWash = Color(0x1F6D7F40),
    )

    val guangchenDusk = Palette(
        id = GUANGCHEN,
        isDark = true,
        bg = Color(0xFF0F1A2E),
        bg2 = Color(0xFF162238),
        card = Color(0xFF1E2A48),
        card2 = Color(0xFF213152),
        text = Color(0xFFE8DCC8),
        text2 = Color(0xFFB0A898),
        text3 = Color(0xFF9A8767),
        brand = Color(0xFFD4B298),
        brandText = Color(0xFF2A2018),
        danger = Color(0xFFF78989),
        warning = Color(0xFFE8C07A),
        green = Color(0xFF8FA080),
        border = Color(0x1AE8DCC8),
        leaf = Color(0xFFA6B784),
        leafInk = Color(0xFFC1D19E),
        leafWash = Color(0x1FA6B784),
    )

    val liquidDawn = Palette(
        id = LIQUID,
        isDark = false,
        bg = Color(0xFFDCE8FA),
        bg2 = Color(0xFFCADBF2),
        card = Color(0xFFF4F8FF),
        card2 = Color(0xFFE6EFFC),
        text = Color(0xFF16263C),
        text2 = Color(0xFF4F6280),
        text3 = Color(0xFF6A7C96),
        brand = Color(0xFF2F6FED),
        brandText = Color(0xFFFFFFFF),
        danger = Color(0xFFD1495B),
        warning = Color(0xFFA86A12),
        green = Color(0xFF2F8F72),
        border = Color(0x1F16263C),
        leaf = Color(0xFF1F8A78),
        leafInk = Color(0xFF1B6F61),
        leafWash = Color(0x241F8A78),
    )

    val liquidDusk = Palette(
        id = LIQUID,
        isDark = true,
        bg = Color(0xFF0B1424),
        bg2 = Color(0xFF111D33),
        card = Color(0xFF16233A),
        card2 = Color(0xFF1C2C48),
        text = Color(0xFFE6EFFF),
        text2 = Color(0xFFA8BCD9),
        text3 = Color(0xFF8296B3),
        brand = Color(0xFF6EA2FF),
        brandText = Color(0xFF081426),
        danger = Color(0xFFFF8A95),
        warning = Color(0xFFF0C07A),
        green = Color(0xFF7FD1B0),
        border = Color(0x24AAC8FF),
        leaf = Color(0xFF8AD3BF),
        leafInk = Color(0xFF8AD3BF),
        leafWash = Color(0x298AD3BF),
    )
}
