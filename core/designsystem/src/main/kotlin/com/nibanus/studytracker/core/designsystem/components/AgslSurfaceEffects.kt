package com.nibanus.studytracker.core.designsystem.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens

/** Maximum subtle static surface grain opacity (`5%`) so grain stays tactile, never noisy. */
const val MAX_SURFACE_GRAIN_OPACITY: Float = 0.05f

/** Default micro-grain opacity (`1.8%`) giving dark Obsidian surfaces an anodized titanium tooth. */
const val DEFAULT_SURFACE_GRAIN_OPACITY: Float = 0.018f

/**
 * Static (zero-time-loop) AGSL film-grain micro-dither shader for Android 13+ (API 33+).
 *
 * Uses a deterministic per-pixel hash so GPU frames stay 100% idle when the UI is still,
 * eliminating 8-bit OLED banding while lending dark anodized surfaces subtle physical texture.
 */
private const val SUBTLE_GRAIN_AGSL: String = """
    uniform float uOpacity;
    half4 main(float2 fragCoord) {
        float h = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);
        float signedNoise = (h - 0.5) * 2.0;
        float shade = signedNoise > 0.0 ? 1.0 : 0.0;
        float alpha = abs(signedNoise) * uOpacity;
        return half4(shade * alpha, shade * alpha, shade * alpha, alpha);
    }
"""

/**
 * Static directional top-left optical specular rim AGSL shader for Android 13+ (API 33+).
 *
 * Smoothly blends a luminous top-left Fresnel catchlight into the subtle perimeter hairline
 * with zero per-frame uniform updates or idle animation loops.
 */
private const val OPTICAL_SPECULAR_RIM_AGSL: String = """
    uniform float2 uResolution;
    uniform half4 uHighlightColor;
    uniform half4 uBorderColor;
    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
        float topFactor = clamp(1.0 - uv.y * 1.45, 0.0, 1.0);
        float leftFactor = clamp(1.0 - uv.x * 0.72, 0.0, 1.0);
        float specular = (topFactor > 0.0 ? pow(topFactor, 1.65) : 0.0) * (0.68 + 0.32 * leftFactor);
        float bottomFade = mix(0.65, 1.0, clamp(1.0 - uv.y * 0.45, 0.0, 1.0));
        half4 baseCol = uBorderColor * half(bottomFade);
        half4 outCol = mix(baseCol, uHighlightColor, half(specular));
        return half4(outCol.rgb * outCol.a, outCol.a);
    }
"""

/**
 * Pure clamping helper for [subtleSurfaceGrain] opacity in `[0f, MAX_SURFACE_GRAIN_OPACITY]`.
 */
fun clampSurfaceGrainOpacity(opacity: Float): Float =
    if (opacity.isNaN()) 0f else opacity.coerceIn(0f, MAX_SURFACE_GRAIN_OPACITY)

/**
 * Evaluates whether the API 33+ AGSL grain shader should execute.
 */
fun shouldRenderSurfaceGrain(
    sdkInt: Int,
    enabled: Boolean,
    reduceTransparency: Boolean,
    opacity: Float,
    isInspectionMode: Boolean = false,
): Boolean =
    sdkInt >= Build.VERSION_CODES.TIRAMISU &&
        enabled &&
        !reduceTransparency &&
        !isInspectionMode &&
        clampSurfaceGrainOpacity(opacity) > 0f

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createGrainShaderBrush(opacity: Float): ShaderBrush? = runCatching {
    val shader = RuntimeShader(SUBTLE_GRAIN_AGSL)
    shader.setFloatUniform("uOpacity", opacity)
    ShaderBrush(shader)
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createSpecularRimShaderBrush(
    widthPx: Float,
    heightPx: Float,
    highlightColor: Color,
    borderColor: Color,
): ShaderBrush? = runCatching {
    val shader = RuntimeShader(OPTICAL_SPECULAR_RIM_AGSL)
    shader.setFloatUniform("uResolution", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
    shader.setFloatUniform(
        "uHighlightColor",
        highlightColor.red,
        highlightColor.green,
        highlightColor.blue,
        highlightColor.alpha,
    )
    shader.setFloatUniform(
        "uBorderColor",
        borderColor.red,
        borderColor.green,
        borderColor.blue,
        borderColor.alpha,
    )
    ShaderBrush(shader)
}.getOrNull()

/**
 * Applies an ultra-subtle static `1%–2%` film-grain micro-dither via AGSL [RuntimeShader]
 * on Android 13+ (API 33+) so Obsidian dark surfaces feel like anodized titanium instead of
 * flat plastic.
 *
 * Strictly zero-cost no-op on API 31–32, in Compose Previews, when [enabled] is `false`, or
 * when `reduceTransparency` is active.
 */
fun Modifier.subtleSurfaceGrain(
    opacity: Float = DEFAULT_SURFACE_GRAIN_OPACITY,
    enabled: Boolean = true,
    reduceTransparency: Boolean? = null,
): Modifier = composed {
    val effectiveReduceTransparency = reduceTransparency ?: StudyTrackerThemeTokens.reduceTransparency
    val isPreview = LocalInspectionMode.current
    val clampedOpacity = clampSurfaceGrainOpacity(opacity)

    if (
        !shouldRenderSurfaceGrain(
            sdkInt = Build.VERSION.SDK_INT,
            enabled = enabled,
            reduceTransparency = effectiveReduceTransparency,
            opacity = clampedOpacity,
            isInspectionMode = isPreview,
        )
    ) {
        return@composed this
    }

    this.drawWithCache {
        val brush = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createGrainShaderBrush(clampedOpacity)
        } else {
            null
        }
        onDrawWithContent {
            drawContent()
            if (brush != null) {
                drawRect(brush = brush)
            }
        }
    }
}

/**
 * Paints a crisp `0.5.dp` directional top-left optical specular catchlight fading around any
 * [shape] (typically a G2 [sv.lib.squircleshape.SquircleShape]) using a static AGSL
 * [RuntimeShader] on API 33+ and a clean directional [Brush.linearGradient] fallback on
 * API 31–32.
 *
 * Optionally layers a soft leading-edge [ambientGlowColor] radial bloom (e.g., active subject
 * tint on the Living Chronometer Capsule).
 */
fun Modifier.opticalSpecularRim(
    shape: Shape,
    borderWidth: Dp = 0.5.dp,
    highlightColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    ambientGlowColor: Color = Color.Transparent,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this

    val palette = StudyTrackerThemeTokens.palette
    val resolvedHighlight = if (highlightColor == Color.Unspecified) palette.specularTopEdge else highlightColor
    val resolvedBorder = if (borderColor == Color.Unspecified) palette.hairline else borderColor
    val isPreview = LocalInspectionMode.current

    this.drawWithCache {
        val strokePx = borderWidth.toPx().coerceAtLeast(0.5f)
        val outline = shape.createOutline(size = size, layoutDirection = layoutDirection, density = this)

        val rimBrush: Brush = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isPreview) {
            createSpecularRimShaderBrush(
                widthPx = size.width,
                heightPx = size.height,
                highlightColor = resolvedHighlight,
                borderColor = resolvedBorder,
            ) ?: fallbackSpecularRimBrush(size.width, size.height, resolvedHighlight, resolvedBorder)
        } else {
            fallbackSpecularRimBrush(size.width, size.height, resolvedHighlight, resolvedBorder)
        }

        val ambientBrush: Brush? = if (ambientGlowColor.alpha > 0f && size.width > 0f && size.height > 0f) {
            Brush.radialGradient(
                0.0f to ambientGlowColor,
                0.70f to ambientGlowColor.copy(alpha = ambientGlowColor.alpha * 0.25f),
                1.0f to Color.Transparent,
                center = Offset(x = size.width * 0.14f, y = size.height * 0.5f),
                radius = (size.width * 0.52f).coerceAtLeast(size.height),
            )
        } else {
            null
        }

        onDrawWithContent {
            drawContent()
            if (ambientBrush != null) {
                drawOutline(outline = outline, brush = ambientBrush)
            }
            drawOutline(
                outline = outline,
                brush = rimBrush,
                style = Stroke(width = strokePx),
            )
        }
    }
}

private fun fallbackSpecularRimBrush(
    widthPx: Float,
    heightPx: Float,
    highlightColor: Color,
    borderColor: Color,
): Brush = Brush.linearGradient(
    0.0f to highlightColor,
    0.34f to borderColor,
    1.0f to borderColor.copy(alpha = borderColor.alpha * 0.65f),
    start = Offset(x = widthPx * 0.12f, y = 0f),
    end = Offset(x = widthPx * 0.88f, y = heightPx.coerceAtLeast(1f)),
)
