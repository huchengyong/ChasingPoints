package cn.dianzaozao.zhuifen.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/**
 * 亮色 / 暗色语义色板，严格对齐 DESIGN.md 3.1 与 iOS AppTheme.swift。
 */
@Immutable
data class AppPalette(
    val isDark: Boolean,
    val page: Color,
    val card: Color,
    val subtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val brandStrong: Color,
    val brandTint: Color,
    /** 文字、描边用的破坏性语义色（DESIGN.md `danger`）；实心破坏性按钮底色用 [AppTheme.danger]。 */
    val danger: Color,
    val success: Color,
    val info: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val heroColors: List<Color>,
)

/**
 * 应用外观偏好，持久化键值为 `theme_mode`（`system` / `light` / `dark`）。
 */
enum class ThemeMode(
    val storageValue: String,
    val title: String,
) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    fun isDarkTheme(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromStorageValue(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/**
 * 追分全局设计 Token，1:1 复刻 iOS `AppTheme.swift` 与 `DESIGN.md`。
 */
object AppTheme {
    val primary = Color(0xFFE0AE12)

    /** 品牌金底上的文字（DESIGN.md 3.1 `brand-on-primary`），对比度 ≥ 4.5:1。 */
    val onPrimary = Color(0xFF231C0B)

    /** 实心破坏性按钮底色（配白字，DESIGN.md `danger-solid`）；文字与描边用 [AppPalette.danger]。 */
    val danger = Color(0xFFDC2626)

    val warning = Color(0xFFF97316)

    // 榜单前三名次徽章色（DESIGN.md 3.2：金 / 冷银渐变 / 铜）。
    val rankGold = primary
    val rankSilverStart = Color(0xFFE3E7EC)
    val rankSilverEnd = Color(0xFFA9B2BD)
    val rankSilverForeground = Color(0xFF2F3640)
    val rankBronze = Color(0xFFC2834B)

    val lightPalette = AppPalette(
        isDark = false,
        page = Color(0xFFF7F4EC),
        card = Color(0xFFFFFFFF),
        subtle = Color(0xFFFAF8F2),
        textPrimary = Color(0xFF231C0B),
        textSecondary = Color(0xFF6E6242),
        textMuted = Color(0xFF9A8C67),
        border = Color(0xFFE9E2CF),
        brandStrong = Color(0xFF8A6200),
        brandTint = Color(0xFFE0AE12).copy(alpha = 0.14f),
        danger = Color(0xFFB91C1C),
        success = Color(0xFF18B05B),
        info = Color(0xFF3B82F6),
        gradientStart = Color(0xFFD9A617),
        gradientEnd = Color(0xFFBB8400),
        heroColors = listOf(Color(0xFF3C2B08), Color(0xFF8F6507), Color(0xFFC69200)),
    )

    val darkPalette = AppPalette(
        isDark = true,
        page = Color(0xFF141109),
        card = Color(0xFF1E180D),
        subtle = Color(0xFF241D10),
        textPrimary = Color(0xFFFFF7E1),
        textSecondary = Color(0xFFD7C89B),
        textMuted = Color(0xFF9F926E),
        border = Color(0xFF3A2E16),
        brandStrong = Color(0xFFF0C542),
        brandTint = Color(0xFFE0AE12).copy(alpha = 0.20f),
        danger = Color(0xFFF87171),
        success = Color(0xFF22C55E),
        info = Color(0xFF60A5FA),
        gradientStart = Color(0xFFE0AE12),
        gradientEnd = Color(0xFFBB8400),
        heroColors = listOf(Color(0xFF1E180D), Color(0xFF241D10)),
    )

    fun palette(isDark: Boolean): AppPalette = if (isDark) darkPalette else lightPalette

    /** 榜单前三名次徽章背景画刷（DESIGN.md 3.2：金 / 冷银斜向渐变 / 铜）。 */
    fun rankMedalBackground(rank: Int, palette: AppPalette): Brush = when (rank) {
        1 -> SolidColor(rankGold)
        2 -> Brush.linearGradient(
            colors = listOf(rankSilverStart, rankSilverEnd),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
        3 -> SolidColor(rankBronze)
        else -> SolidColor(palette.subtle)
    }

    /** 榜单前三名次徽章文字色（DESIGN.md 3.2：金白字 / 银 #2F3640 / 铜白字）。 */
    fun rankMedalForeground(rank: Int, palette: AppPalette): Color = when (rank) {
        1, 3 -> Color.White
        2 -> rankSilverForeground
        else -> palette.textSecondary
    }
}

val LocalAppPalette = staticCompositionLocalOf { AppTheme.lightPalette }

@Composable
fun ChasingPointsTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = themeMode.isDarkTheme(systemDark = isSystemInDarkTheme())
    val palette = AppTheme.palette(isDark = isDark)
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = AppTheme.primary,
            onPrimary = AppTheme.onPrimary,
            primaryContainer = palette.brandTint,
            onPrimaryContainer = palette.brandStrong,
            secondary = palette.brandStrong,
            onSecondary = AppTheme.onPrimary,
            background = palette.page,
            onBackground = palette.textPrimary,
            surface = palette.card,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.subtle,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = AppTheme.primary,
            onPrimary = AppTheme.onPrimary,
            primaryContainer = palette.brandTint,
            onPrimaryContainer = palette.brandStrong,
            secondary = palette.brandStrong,
            onSecondary = Color.White,
            background = palette.page,
            onBackground = palette.textPrimary,
            surface = palette.card,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.subtle,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalAppPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
