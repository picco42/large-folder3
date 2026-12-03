package com.example.ui.motion

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.FolderBgStyles
import kotlin.math.roundToInt

data class FolderCardBlurColors(
    val cardTint: Color,
    val highlightEdge: Color,
    val opaqueCollapseShield: Color,
    val contentColor: Color,
    val overflowCircleColor: Color
)

/**
 * Single tunable specification for the One UI-style open folder: blur radius, dim over the home
 * screen, container tint (with and without blur), hairline edge and corner radius, shared by every
 * folder size and every Large Icon surface.
 */
object FolderBlurSpec {
    // Android 12+ system cross-window backdrop blur tuned to One UI (dissolves home icons into broad gradients)
    val MAX_BLUR_RADIUS_DP = 58.dp
    val IN_APP_STATIC_BLUR_DP = 38.dp

    // Black dim over the home screen, matched to how much softening the backdrop already does
    const val SYSTEM_BLUR_SCRIM_ALPHA = 0.34f
    const val SAMSUNG_BLUR_SCRIM_ALPHA = 0.46f
    const val DIM_ONLY_SCRIM_ALPHA = 0.80f

    // Translucent folder container over a blurred backdrop
    const val CARD_TINT_ALPHA_LIGHT = 0.74f
    const val CARD_TINT_ALPHA_DARK = 0.55f
    const val CARD_TINT_ALPHA_CLEAR = 0.12f

    // Near-solid folder container when there is no blur, so labels stay readable
    const val FALLBACK_CARD_TINT_ALPHA_LIGHT = 0.94f
    const val FALLBACK_CARD_TINT_ALPHA_DARK = 0.94f
    const val FALLBACK_CARD_TINT_ALPHA_CLEAR = 0.14f

    // Hairline edge around the container (One UI shows almost none)
    const val HIGHLIGHT_EDGE_ALPHA_LIGHT = 0.18f
    const val HIGHLIGHT_EDGE_ALPHA_DARK = 0.06f
    val HIGHLIGHT_EDGE_WIDTH = 1.dp

    // Shared expanded card corner radius & blur ramp bounds
    const val EXPANDED_CARD_CORNER_RADIUS_DP = 36f
    // Blur and dim must be fully gone before the card starts fading out (final 8% of progress),
    // otherwise the real widget is exposed while still blurred and then snaps sharp.
    const val BLUR_RAMP_START = 0.10f
    const val BLUR_RAMP_END = 1f
    const val SCRIM_RAMP_START = 0.08f
    const val PREDICTIVE_BACK_BLUR_MIN_FACTOR = 0.80f

    fun maxBlurRadiusPx(density: Density): Int =
        with(density) { MAX_BLUR_RADIUS_DP.toPx().roundToInt().coerceIn(48, 200) }

    /**
     * Animates blur, scrim, and tint identically with the container-transform [progress],
     * reaching `0f` the exact frame the collapsing card lands on the home-screen widget.
     */
    fun computeBlurProgress(progress: Float): Float {
        val span = (BLUR_RAMP_END - BLUR_RAMP_START).coerceAtLeast(0.01f)
        return ((progress.coerceIn(0f, 1f) - BLUR_RAMP_START) / span).coerceIn(0f, 1f)
    }

    /**
     * Synchronizes cross-window blur & scrim progress across both container open/close progress
     * and active predictive-back gesture progress so WindowManager blur never freezes or snaps
     * when transitioning from back swipe into collapse/cancel.
     */
    fun computeEffectiveBlurProgress(
        containerProgress: Float,
        backDragProgress: Float = 0f
    ): Float {
        val container = computeBlurProgress(containerProgress)
        val backFactor = 1f - (1f - PREDICTIVE_BACK_BLUR_MIN_FACTOR) * backDragProgress.coerceIn(0f, 1f)
        return (container * backFactor).coerceIn(0f, 1f)
    }

    /** Scrim fade 0..1; reaches 0 as the card begins to fade onto the real widget. */
    fun computeScrimProgress(progress: Float): Float =
        ((progress.coerceIn(0f, 1f) - SCRIM_RAMP_START) / (1f - SCRIM_RAMP_START)).coerceIn(0f, 1f)

    fun scrimAlpha(mode: FolderBackdropMode): Float = when (mode) {
        FolderBackdropMode.SYSTEM_BLUR -> SYSTEM_BLUR_SCRIM_ALPHA
        FolderBackdropMode.SAMSUNG_BLUR -> SAMSUNG_BLUR_SCRIM_ALPHA
        FolderBackdropMode.DIM_ONLY -> DIM_ONLY_SCRIM_ALPHA
    }

    fun scrimAlpha(isBlurEnabled: Boolean): Float = scrimAlpha(
        if (isBlurEnabled) FolderBackdropMode.SYSTEM_BLUR else FolderBackdropMode.DIM_ONLY
    )

    fun cardTintAlpha(bgStyle: String, isSystemDark: Boolean, isBlurEnabled: Boolean): Float {
        val lightTone = when (bgStyle) {
            FolderBgStyles.FROSTED_LIGHT -> true
            FolderBgStyles.FROSTED_DARK, FolderBgStyles.CLEAR -> false
            else -> !isSystemDark
        }
        return when {
            bgStyle == FolderBgStyles.CLEAR -> {
                if (isBlurEnabled) CARD_TINT_ALPHA_CLEAR else FALLBACK_CARD_TINT_ALPHA_CLEAR
            }
            lightTone -> {
                if (isBlurEnabled) CARD_TINT_ALPHA_LIGHT else FALLBACK_CARD_TINT_ALPHA_LIGHT
            }
            else -> {
                if (isBlurEnabled) CARD_TINT_ALPHA_DARK else FALLBACK_CARD_TINT_ALPHA_DARK
            }
        }
    }

    fun resolveCardColors(
        bgStyle: String,
        isSystemDark: Boolean,
        isBlurEnabled: Boolean,
        dynamicSurfaceColor: Color,
        dynamicOnSurface: Color,
        dynamicPrimary: Color
    ): FolderCardBlurColors {
        val tintAlpha = cardTintAlpha(bgStyle, isSystemDark, isBlurEnabled)
        return when (bgStyle) {
            FolderBgStyles.FROSTED_LIGHT -> FolderCardBlurColors(
                cardTint = Color(0xFFF8FAFC).copy(alpha = tintAlpha),
                highlightEdge = Color.White.copy(alpha = HIGHLIGHT_EDGE_ALPHA_LIGHT),
                opaqueCollapseShield = Color(0xFFF5F8FA),
                contentColor = Color(0xFF0F172A),
                overflowCircleColor = Color(0x1A0F172A)
            )
            FolderBgStyles.DYNAMIC -> {
                val baseColor = if (isSystemDark) Color(0xFF1C2029) else Color(0xFFF4F6FA)
                val blendedBase = Color(
                    red = (dynamicSurfaceColor.red * 0.45f) + (baseColor.red * 0.55f),
                    green = (dynamicSurfaceColor.green * 0.45f) + (baseColor.green * 0.55f),
                    blue = (dynamicSurfaceColor.blue * 0.45f) + (baseColor.blue * 0.55f),
                    alpha = 1f
                )
                FolderCardBlurColors(
                    cardTint = blendedBase.copy(alpha = tintAlpha),
                    highlightEdge = Color.White.copy(
                        alpha = if (isSystemDark) HIGHLIGHT_EDGE_ALPHA_DARK else HIGHLIGHT_EDGE_ALPHA_LIGHT
                    ),
                    opaqueCollapseShield = dynamicSurfaceColor.copy(alpha = 1f),
                    contentColor = dynamicOnSurface,
                    overflowCircleColor = dynamicPrimary.copy(alpha = 0.16f)
                )
            }
            FolderBgStyles.CLEAR -> FolderCardBlurColors(
                cardTint = Color.White.copy(alpha = tintAlpha),
                highlightEdge = Color.White.copy(alpha = HIGHLIGHT_EDGE_ALPHA_DARK),
                opaqueCollapseShield = Color(0xFF141B29),
                contentColor = Color.White,
                overflowCircleColor = Color(0x26FFFFFF)
            )
            else -> FolderCardBlurColors(
                cardTint = Color(0xFF2A2A30).copy(alpha = tintAlpha),
                highlightEdge = Color.White.copy(alpha = HIGHLIGHT_EDGE_ALPHA_DARK),
                opaqueCollapseShield = Color(0xFF161E2E),
                contentColor = Color.White,
                overflowCircleColor = Color(0x26FFFFFF)
            )
        }
    }
}
