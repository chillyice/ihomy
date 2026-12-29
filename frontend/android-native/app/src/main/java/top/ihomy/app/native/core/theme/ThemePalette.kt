package top.ihomy.app.nativeclient.core.theme

import androidx.compose.ui.graphics.Color

data class ThemeOption(val id: String, val label: String)

/**
 * ihomy 暖居、光尘 × 晨暮两档色板,移植自 main.css 的 --color-* / --leaf-* 与 iOS 原生工程。
 * primary/accent/line 与 web 的 --color-primary / --color-accent / --color-line 同值。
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
    val primary: Color,
    val accent: Color,
    val brand: Color,
    val brandText: Color,
    val danger: Color,
    val warning: Color,
    val green: Color,
    val line: Color,
    val border: Color,
    val leaf: Color,
    val leafInk: Color,
    val leafWash: Color,
    val dialogScrim: Color,
) {
    /** 暖居主题有专门的纸纹 / 书布装帧 */
    val isWarm: Boolean get() = id == ThemePalettes.WARM
}

object ThemePalettes {
    const val WARM = "warm"
    const val GUANGCHEN = "guangchen"
    const val DAWN = "dawn"
    const val DUSK = "dusk"

    val themes: List<ThemeOption> = listOf(
        ThemeOption(WARM, "暖居"),
        ThemeOption(GUANGCHEN, "光尘"),
    )

    fun isValidTheme(id: String): Boolean = themes.any { it.id == id }

    fun palette(theme: String, mode: String): Palette {
        val dark = mode == DUSK
        return when (theme) {
            GUANGCHEN -> if (dark) guangchenDusk else guangchenDawn
            else -> if (dark) warmDusk else warmDawn
        }
    }

    val warmDawn = Palette(
        dialogScrim = Color(0x573A2E22),
        id = WARM,
        isDark = false,
        bg = Color(0xFFF1E7D6),
        bg2 = Color(0xFFE4D5BF),
        card = Color(0xFFFBF3E4),
        card2 = Color(0xFFEBDCC6),
        text = Color(0xFF4A3A2B),
        text2 = Color(0xFF645341),
        text3 = Color(0xFF6A5A46),
        primary = Color(0xFF8A6A4E),
        accent = Color(0xFFA3564E),
        brand = Color(0xFF866448),
        brandText = Color(0xFFFBF3E4),
        danger = Color(0xFFB4544C),
        warning = Color(0xFF96681A),
        green = Color(0xFF7C8B6C),
        line = Color(0x1A8A6A4E),
        border = Color(0x248A6A4E),
        leaf = Color(0xFF6D7F40),
        leafInk = Color(0xFF50622F),
        leafWash = Color(0x1F6D7F40),
    )

    val warmDusk = Palette(
        dialogScrim = Color(0x9E0C0805),
        id = WARM,
        isDark = true,
        bg = Color(0xFF241A12),
        bg2 = Color(0xFF2E2217),
        card = Color(0xFF33241A),
        card2 = Color(0xFF3D2C20),
        text = Color(0xFFEFE0C8),
        text2 = Color(0xFFC0A98C),
        text3 = Color(0xFFB19D7F),
        primary = Color(0xFFEFE0C8),
        accent = Color(0xFFE19A8C),
        brand = Color(0xFFC9A16E),
        brandText = Color(0xFF33241A),
        danger = Color(0xFFE8908A),
        warning = Color(0xFFE0B476),
        green = Color(0xFF8FA080),
        line = Color(0x1FC9A16E),
        border = Color(0x29C9A16E),
        leaf = Color(0xFFA6B784),
        leafInk = Color(0xFFC1D19E),
        leafWash = Color(0x26A6B784),
    )

    val guangchenDawn = Palette(
        dialogScrim = Color(0x6B261D15),
        id = GUANGCHEN,
        isDark = false,
        bg = Color(0xFFEDE4D3),
        bg2 = Color(0xFFE2D5BC),
        card = Color(0xFFFAF6EC),
        card2 = Color(0xFFE8DEC8),
        text = Color(0xFF3A2E22),
        text2 = Color(0xFF645342),
        text3 = Color(0xFF6A5A49),
        primary = Color(0xFF3A2E22),
        accent = Color(0xFFA8483A),
        brand = Color(0xFF906244),
        brandText = Color(0xFFFFFFFF),
        danger = Color(0xFFC45656),
        warning = Color(0xFF9C6F1A),
        green = Color(0xFF6F8060),
        line = Color(0x1F3A2E22),
        border = Color(0x1F3A2E22),
        leaf = Color(0xFF6D7F40),
        leafInk = Color(0xFF50622F),
        leafWash = Color(0x1F6D7F40),
    )

    val guangchenDusk = Palette(
        dialogScrim = Color(0x94040810),
        id = GUANGCHEN,
        isDark = true,
        bg = Color(0xFF0F1A2E),
        bg2 = Color(0xFF162238),
        card = Color(0xFF1E2A48),
        card2 = Color(0xFF213152),
        text = Color(0xFFE8DCC8),
        text2 = Color(0xFFB0A898),
        text3 = Color(0xFFB19D7F),
        primary = Color(0xFFE8DCC8),
        accent = Color(0xFFE0958A),
        brand = Color(0xFFD4B298),
        brandText = Color(0xFF2A2018),
        danger = Color(0xFFF78989),
        warning = Color(0xFFE8C07A),
        green = Color(0xFF8FA080),
        line = Color(0x1AE8DCC8),
        border = Color(0x1AE8DCC8),
        leaf = Color(0xFFA6B784),
        leafInk = Color(0xFFC1D19E),
        leafWash = Color(0x26A6B784),
    )
}
