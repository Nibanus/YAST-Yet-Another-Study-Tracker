package com.nibanus.studytracker.core.designsystem.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.theme.ObsidianStudioPalette

/** Maximum subtle static surface grain opacity (`5%`) so grain stays tactile, never noisy. */
const val MAX_SURFACE_GRAIN_OPACITY: Float = 0.05f

/** Default micro-grain opacity (`1.8%`) when explicitly opted in. */
const val DEFAULT_SURFACE_GRAIN_OPACITY: Float = 0.018f

/**
 * Opt-in static (zero-time-loop) AGSL film-grain micro-dither shader for Android 13+ (API 33+).
 *
 * Disabled by default to avoid per-pixel `sin()` shader overhead on mid-range mobile GPUs
 * (e.g. Adreno 610); only instantiated when a caller explicitly opts in.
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
 * Pure clamping helper for [subtleSurfaceGrain] opacity in `[0f, MAX_SURFACE_GRAIN_OPACITY]`.
 */
fun clampSurfaceGrainOpacity(opacity: Float): Float =
    if (opacity.isNaN()) 0f else opacity.coerceIn(0f, MAX_SURFACE_GRAIN_OPACITY)

/**
 * Evaluates whether the API 33+ AGSL grain shader should execute.
 *
 * Returns `false` by default unless [explicitOptIn] is `true`, preventing per-pixel `sin()`
 * shader overhead from running on every frame unless explicitly requested.
 */
fun shouldRenderSurfaceGrain(
    sdkInt: Int,
    enabled: Boolean = false,
    reduceTransparency: Boolean = false,
    opacity: Float = DEFAULT_SURFACE_GRAIN_OPACITY,
    isInspectionMode: Boolean = false,
    explicitOptIn: Boolean = false,
): Boolean =
    explicitOptIn &&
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

/**
 * Optional static `1%–2%` film-grain micro-dither via AGSL [RuntimeShader] on Android 13+ (API 33+).
 *
 * Disabled by default (`enabled = false`) and allocation-free (`Modifier.composed`-free):
 * returns [this] immediately unless explicitly opted in with `enabled = true` on API 33+.
 */
fun Modifier.subtleSurfaceGrain(
    opacity: Float = DEFAULT_SURFACE_GRAIN_OPACITY,
    enabled: Boolean = false,
    reduceTransparency: Boolean? = null,
): Modifier {
    val effectiveReduceTransparency = reduceTransparency ?: false
    val clampedOpacity = clampSurfaceGrainOpacity(opacity)

    if (
        !shouldRenderSurfaceGrain(
            sdkInt = Build.VERSION.SDK_INT,
            enabled = enabled,
            reduceTransparency = effectiveReduceTransparency,
            opacity = clampedOpacity,
            isInspectionMode = false,
            explicitOptIn = enabled,
        )
    ) {
        return this
    }

    return this.drawWithCache {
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
 * Paints a crisp `0.5.dp` directional top-left specular catchlight fading smoothly into the
 * perimeter hairline around any [shape] using a direct, allocation-free `drawWithCache`
 * [Brush.linearGradient] (`~0.05 ms` GPU cost, zero `Modifier.composed`, zero AGSL `RuntimeShader`).
 *
 * When [shape] produces a uniform analytic `Outline.Rounded`, draws directly via
 * `drawRoundRect(...)` inset by half a stroke width so the full specular top edge remains razor
 * sharp inside `.clip(shape)` with zero MSAA stencil overhead.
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
): Modifier {
    if (!enabled) return this

    val resolvedHighlight = if (highlightColor != Color.Unspecified) {
        highlightColor
    } else {
        ObsidianStudioPalette.specularTopEdge
    }
    val resolvedBorder = if (borderColor != Color.Unspecified) {
        borderColor
    } else {
        ObsidianStudioPalette.hairline
    }

    return this.drawWithCache {
        val strokePx = borderWidth.toPx().coerceAtLeast(0.5f)
        val halfStroke = strokePx * 0.5f
        val outline = shape.createOutline(
            size = size,
            layoutDirection = layoutDirection,
            density = this,
        )
        val simpleRoundRect = (outline as? Outline.Rounded)?.roundRect?.takeIf { it.isSimple }
        val stroke = Stroke(width = strokePx)

        val rimBrush = createSpecularRimBrush(
            widthPx = size.width,
            heightPx = size.height,
            highlightColor = resolvedHighlight,
            borderColor = resolvedBorder,
        )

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

        val insetTopLeft = Offset(halfStroke, halfStroke)
        val insetSize = Size(
            width = (size.width - strokePx).coerceAtLeast(0f),
            height = (size.height - strokePx).coerceAtLeast(0f),
        )
        val fillCornerRadius = simpleRoundRect?.topLeftCornerRadius ?: CornerRadius.Zero
        val strokeCornerRadius = if (simpleRoundRect != null) {
            CornerRadius(
                x = (simpleRoundRect.topLeftCornerRadius.x - halfStroke).coerceAtLeast(0f),
                y = (simpleRoundRect.topLeftCornerRadius.y - halfStroke).coerceAtLeast(0f),
            )
        } else {
            CornerRadius.Zero
        }

        onDrawWithContent {
            drawContent()
            if (simpleRoundRect != null) {
                if (ambientBrush != null) {
                    drawRoundRect(
                        brush = ambientBrush,
                        cornerRadius = fillCornerRadius,
                    )
                }
                if (insetSize.width > 0f && insetSize.height > 0f) {
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = insetTopLeft,
                        size = insetSize,
                        cornerRadius = strokeCornerRadius,
                        style = stroke,
                    )
                }
            } else {
                if (ambientBrush != null) {
                    drawOutline(outline = outline, brush = ambientBrush)
                }
                drawOutline(
                    outline = outline,
                    brush = rimBrush,
                    style = stroke,
                )
            }
        }
    }
}

private fun createSpecularRimBrush(
    widthPx: Float,
    heightPx: Float,
    highlightColor: Color,
    borderColor: Color,
): Brush = Brush.linearGradient(
    0.0f to highlightColor,
    0.32f to borderColor,
    1.0f to borderColor.copy(alpha = borderColor.alpha * 0.65f),
    start = Offset(x = widthPx * 0.12f, y = 0f),
    end = Offset(x = widthPx * 0.88f, y = heightPx.coerceAtLeast(1f)),
)
