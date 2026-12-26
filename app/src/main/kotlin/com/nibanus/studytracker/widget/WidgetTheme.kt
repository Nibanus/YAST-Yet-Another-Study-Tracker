package com.nibanus.studytracker.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider as GlanceColorProvider

/**
 * Adaptive Obsidian (dark) & Alabaster (light) design tokens for Home Screen Glance widgets.
 */
internal object WidgetThemeTokens {

    val glanceColorProviders = ColorProviders(
        light = lightColorScheme(
            primary = Color(0xFF2B5CE6),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE5ECFC),
            onPrimaryContainer = Color(0xFF1D4ED8),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF0D0F14),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF0D0F14),
            surfaceVariant = Color(0xFFF3F4F6),
            onSurfaceVariant = Color(0xFF4F5768),
        ),
        dark = darkColorScheme(
            primary = Color(0xFF7B9CFF),
            onPrimary = Color(0xFF080D1A),
            primaryContainer = Color(0xFF1E263B),
            onPrimaryContainer = Color(0xFFC5D5FF),
            background = Color(0xFF111318),
            onBackground = Color(0xFFF5F7FA),
            surface = Color(0xFF111318),
            onSurface = Color(0xFFF5F7FA),
            surfaceVariant = Color(0xFF1A1E27),
            onSurfaceVariant = Color(0xFF9BA3B4),
        ),
    )

    // Primary container canvas: Obsidian #111318 (dark) / crisp Alabaster #FFFFFF (light)
    val surfaceContainer: GlanceColorProvider = ColorProvider(
        day = Color(0xFFFFFFFF),
        night = Color(0xFF111318),
    )

    // Subtle elevated tile/button surface
    val surfaceTile: GlanceColorProvider = ColorProvider(
        day = Color(0xFFF3F4F7),
        night = Color(0xFF1A1E27),
    )

    // Highlighted tile surface when subject is active
    val surfaceTileActive: GlanceColorProvider = ColorProvider(
        day = Color(0xFFE9EFFC),
        night = Color(0xFF212838),
    )

    // Progress bar empty track
    val progressTrack: GlanceColorProvider = ColorProvider(
        day = Color(0xFFE6E8EE),
        night = Color(0xFF232834),
    )

    // Primary & secondary inks
    val inkPrimary: GlanceColorProvider = ColorProvider(
        day = Color(0xFF111318),
        night = Color(0xFFF5F7FA),
    )

    val inkSecondary: GlanceColorProvider = ColorProvider(
        day = Color(0xFF525B6C),
        night = Color(0xFF9BA3B4),
    )

    // Badge containers & semantic state accents
    val badgeSurface: GlanceColorProvider = ColorProvider(
        day = Color(0xFFEFF2F7),
        night = Color(0xFF1E2330),
    )

    val stateActive: GlanceColorProvider = ColorProvider(
        day = Color(0xFF059669),
        night = Color(0xFF34D399),
    )

    val stateActiveContainer: GlanceColorProvider = ColorProvider(
        day = Color(0xFFE5F6EF),
        night = Color(0xFF162C27),
    )

    val statePaused: GlanceColorProvider = ColorProvider(
        day = Color(0xFFD97706),
        night = Color(0xFFFBBF24),
    )

    val statePausedContainer: GlanceColorProvider = ColorProvider(
        day = Color(0xFFFEF3E2),
        night = Color(0xFF2E2414),
    )

    val stopButtonSurface: GlanceColorProvider = ColorProvider(
        day = Color(0xFFFDECEC),
        night = Color(0xFF2C1B1E),
    )

    val stopButtonTint: GlanceColorProvider = ColorProvider(
        day = Color(0xFFDC2626),
        night = Color(0xFFF87171),
    )

    val onSolidAccent: GlanceColorProvider = ColorProvider(
        day = Color(0xFFFFFFFF),
        night = Color(0xFF090B10),
    )

    val disabledActionSurface: GlanceColorProvider = ColorProvider(
        day = Color(0xFFEAECEF),
        night = Color(0xFF1F232E),
    )

    val disabledActionTint: GlanceColorProvider = ColorProvider(
        day = Color(0xFF8C94A4),
        night = Color(0xFF666F82),
    )

    // Consistency heatmap 5-tier adaptive Obsidian / Alabaster palette
    val heatmapLevel0: GlanceColorProvider = ColorProvider(
        day = Color(0xFFE8ECF2),
        night = Color(0xFF1D222D),
    )

    val heatmapLevel1: GlanceColorProvider = ColorProvider(
        day = Color(0xFFC7D8FA),
        night = Color(0xFF1F3054),
    )

    val heatmapLevel2: GlanceColorProvider = ColorProvider(
        day = Color(0xFF8CB0F5),
        night = Color(0xFF2D4D8C),
    )

    val heatmapLevel3: GlanceColorProvider = ColorProvider(
        day = Color(0xFF4D7FE8),
        night = Color(0xFF4677D4),
    )

    val heatmapLevel4: GlanceColorProvider = ColorProvider(
        day = Color(0xFF2352D1),
        night = Color(0xFF7B9CFF),
    )

    val heatmapRestSurface: GlanceColorProvider = ColorProvider(
        day = Color(0xFFE4F0EC),
        night = Color(0xFF1A2A27),
    )

    val heatmapRestIndicator: GlanceColorProvider = ColorProvider(
        day = Color(0xFF0F766E),
        night = Color(0xFF5EEAD4),
    )

    val heatmapTodayIndicator: GlanceColorProvider = ColorProvider(
        day = Color(0xFF1D4ED8),
        night = Color(0xFFE0EAFF),
    )

    fun heatmapLevelColor(level: Int): GlanceColorProvider = when (level.coerceIn(0, 4)) {
        0 -> heatmapLevel0
        1 -> heatmapLevel1
        2 -> heatmapLevel2
        3 -> heatmapLevel3
        else -> heatmapLevel4
    }

    fun adaptiveSubjectColor(lightArgb: Int, darkArgb: Int): GlanceColorProvider =
        ColorProvider(
            day = Color(lightArgb),
            night = Color(darkArgb),
        )
}

/**
 * Pre-rendered crisp anti-aliased alpha-mask bitmaps for Play / Pause / Stop widget controls.
 *
 * Cached once per process (~9 KB total) and tinted dynamically via `ColorFilter.tint(ColorProvider)`
 * so icons stay razor-sharp in both light and dark modes across every Android 12–16 launcher
 * without relying on inconsistent OEM symbol/emoji fonts.
 */
internal object WidgetIconBitmaps {
    private const val SIZE_PX = 48

    val play: Bitmap by lazy {
        Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.FILL
                pathEffect = CornerPathEffect(4.5f)
            }
            val path = Path().apply {
                // Slightly optically shifted right so the triangle centers perceptually in a circle.
                moveTo(16f, 10f)
                lineTo(38f, 24f)
                lineTo(16f, 38f)
                close()
            }
            canvas.drawPath(path, paint)
        }
    }

    val pause: Bitmap by lazy {
        Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(13f, 11f, 21f, 37f), 3.5f, 3.5f, paint)
            canvas.drawRoundRect(RectF(27f, 11f, 35f, 37f), 3.5f, 3.5f, paint)
        }
    }

    val stop: Bitmap by lazy {
        Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(13f, 13f, 35f, 35f), 4.5f, 4.5f, paint)
        }
    }
}
