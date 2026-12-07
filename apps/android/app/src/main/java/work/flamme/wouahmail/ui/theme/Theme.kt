package work.flamme.wouahmail.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import work.flamme.wouahmail.core.ThemePreference

/**
 * Wouah Mail design system (port of `ui/theme.ts`): « encre », a deep indigo
 * accent on cool slate neutrals.
 */
@Immutable
data class AppColors(
    val background: Color, val surface: Color, val surfaceAlt: Color, val border: Color,
    val text: Color, val textSecondary: Color, val textMuted: Color,
    val primary: Color, val onPrimary: Color, val primaryContainer: Color, val onPrimaryContainer: Color,
    val brand: Color, val danger: Color, val dangerContainer: Color, val success: Color, val warning: Color,
    val unreadBadge: Color, val chatBackground: Color,
    val bubbleIncoming: Color, val bubbleOutgoing: Color, val bubbleIncomingText: Color, val bubbleOutgoingText: Color,
    val quoteBackground: Color, val link: Color, val chip: Color, val chipText: Color,
    val fab: Color, val onFab: Color, val scrim: Color, val groupedBackground: Color, val card: Color,
    val separator: Color, val inverseSurface: Color, val onInverseSurface: Color, val inversePrimary: Color,
    val isDark: Boolean,
)

val LightColors = AppColors(
    background = Color(0xFFFFFFFF), surface = Color(0xFFFFFFFF), surfaceAlt = Color(0xFFF1F2F6), border = Color(0xFFE3E5EC),
    text = Color(0xFF15171E), textSecondary = Color(0xFF5B6072), textMuted = Color(0xFF8B90A1),
    primary = Color(0xFF3A4CD1), onPrimary = Color.White, primaryContainer = Color(0xFFE7E9FB), onPrimaryContainer = Color(0xFF1D2780),
    brand = Color(0xFF15171E), danger = Color(0xFFD2383F), dangerContainer = Color(0xFFFCE9EA), success = Color(0xFF1E8E5A), warning = Color(0xFFB86E0A),
    unreadBadge = Color(0xFF3A4CD1), chatBackground = Color(0xFFF3F4F8),
    bubbleIncoming = Color.White, bubbleOutgoing = Color(0xFFE4E7FB), bubbleIncomingText = Color(0xFF15171E), bubbleOutgoingText = Color(0xFF15171E),
    quoteBackground = Color(0x0F1D2780), link = Color(0xFF3142C2), chip = Color(0xFFF1F2F6), chipText = Color(0xFF4A4F61),
    fab = Color(0xFF3A4CD1), onFab = Color.White, scrim = Color(0x660C0E16), groupedBackground = Color(0xFFF3F4F8), card = Color.White,
    separator = Color(0xFFECEDF2), inverseSurface = Color(0xFF23252E), onInverseSurface = Color(0xFFF2F3F7), inversePrimary = Color(0xFFA9B3FF),
    isDark = false,
)

val DarkColors = AppColors(
    background = Color(0xFF101217), surface = Color(0xFF171A21), surfaceAlt = Color(0xFF1F232C), border = Color(0xFF2A2E39),
    text = Color(0xFFECEEF3), textSecondary = Color(0xFFA4A9B7), textMuted = Color(0xFF757B8C),
    primary = Color(0xFF97A3FF), onPrimary = Color(0xFF121848), primaryContainer = Color(0xFF272E5E), onPrimaryContainer = Color(0xFFDEE2FF),
    brand = Color(0xFFECEEF3), danger = Color(0xFFF27A7F), dangerContainer = Color(0xFF3A1D21), success = Color(0xFF55C690), warning = Color(0xFFE6AA52),
    unreadBadge = Color(0xFF97A3FF), chatBackground = Color(0xFF101217),
    bubbleIncoming = Color(0xFF1F232C), bubbleOutgoing = Color(0xFF2B3370), bubbleIncomingText = Color(0xFFECEEF3), bubbleOutgoingText = Color(0xFFECEEF3),
    quoteBackground = Color(0x3D000000), link = Color(0xFFAEB8FF), chip = Color(0xFF1F232C), chipText = Color(0xFFBAC0CC),
    fab = Color(0xFF97A3FF), onFab = Color(0xFF121848), scrim = Color(0x8C000000), groupedBackground = Color(0xFF101217), card = Color(0xFF181B22),
    separator = Color(0xFF252932), inverseSurface = Color(0xFFE6E8EF), onInverseSurface = Color(0xFF1A1C23), inversePrimary = Color(0xFF3A4CD1),
    isDark = true,
)

data class AvatarTint(val bg: Color, val fg: Color)

val AvatarTintsLight = listOf(
    AvatarTint(Color(0xFFE3E7FC), Color(0xFF2F3DA8)), AvatarTint(Color(0xFFDDF1EA), Color(0xFF17694A)),
    AvatarTint(Color(0xFFFBE8D7), Color(0xFF99510F)), AvatarTint(Color(0xFFF7E1E7), Color(0xFFA3304F)),
    AvatarTint(Color(0xFFEBE2F8), Color(0xFF5D3699)), AvatarTint(Color(0xFFDCEEF6), Color(0xFF1C6383)),
    AvatarTint(Color(0xFFEFEBDA), Color(0xFF6E5A12)), AvatarTint(Color(0xFFE6E8EC), Color(0xFF454B5A)),
)
val AvatarTintsDark = listOf(
    AvatarTint(Color(0xFF2B3266), Color(0xFFC9D0FF)), AvatarTint(Color(0xFF173D31), Color(0xFF9FE0C5)),
    AvatarTint(Color(0xFF45301C), Color(0xFFF5C799)), AvatarTint(Color(0xFF472331), Color(0xFFF4B3C5)),
    AvatarTint(Color(0xFF362752), Color(0xFFD5C1F5)), AvatarTint(Color(0xFF16394A), Color(0xFFA5D7EE)),
    AvatarTint(Color(0xFF3B351C), Color(0xFFE3D59A)), AvatarTint(Color(0xFF2C303A), Color(0xFFC6CAD4)),
)

object Spacing { val xs = 4.dp; val sm = 8.dp; val md = 12.dp; val lg = 16.dp; val xl = 24.dp; val xxl = 32.dp }
object Radius { val sm = 8.dp; val md = 12.dp; val lg = 18.dp; val pill = 999.dp }
object FontSize { val xs = 11.sp; val sm = 13.sp; val md = 15.sp; val lg = 18.sp; val xl = 22.sp; val xxl = 28.sp }

val LocalAppColors = staticCompositionLocalOf { LightColors }

/** Shortcut: `colors.primary` inside any composable. */
val colors: AppColors @Composable get() = LocalAppColors.current

object Type {
    private fun s(size: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontSize = size, lineHeight = size * 1.4f, fontWeight = weight)
    val body = s(FontSize.md)
    val bodyMedium = s(FontSize.md, FontWeight.Medium)
    val bodySemibold = s(FontSize.md, FontWeight.SemiBold)
    val caption = s(FontSize.sm)
    val label = s(FontSize.sm, FontWeight.Medium).copy(letterSpacing = 0.4.sp)
    val subtitle = s(FontSize.lg, FontWeight.SemiBold)
    val title = s(FontSize.xl, FontWeight.Bold)
    val big = s(FontSize.xxl, FontWeight.Bold)
    val tiny = s(FontSize.xs)
}

@Composable
fun WouahTheme(preference: ThemePreference = ThemePreference.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (preference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val c = if (dark) DarkColors else LightColors
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.primary, onPrimary = c.onPrimary, primaryContainer = c.primaryContainer, onPrimaryContainer = c.onPrimaryContainer,
        background = c.background, onBackground = c.text, surface = c.surface, onSurface = c.text,
        surfaceVariant = c.surfaceAlt, onSurfaceVariant = c.textSecondary, outline = c.border, outlineVariant = c.separator,
        error = c.danger, errorContainer = c.dangerContainer, inverseSurface = c.inverseSurface, inverseOnSurface = c.onInverseSurface,
        inversePrimary = c.inversePrimary, scrim = c.scrim,
        surfaceContainer = c.surface, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surfaceAlt, surfaceContainerLow = c.surface,
    )
    // Status and navigation bar icons follow the app's theme, not the phone's:
    // dark icons on the light theme, light icons on the dark one.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
