@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The launcher's small, quiet palette: flat surfaces, clear type, one accent. */
object UI {
    val Background = Color(0xFF0A0D11)
    val Card = Color(0xEE171C22)
    val CardSoft = Color(0xD9141A20)
    val Hairline = Color(0x1FFFFFFF)
    val Text = Color(0xFFF6F8FB)
    val TextDim = Color(0x9EFFFFFF)
    val TextFaint = Color(0x66FFFFFF)
    val Accent = Color(0xFF8AB4F8)
}

/**
 * A plain matte card: one flat colour, hairline edge, rounded corners. No blur, no gloss —
 * the quiet Pixel-like look.
 */
@Composable
fun CardSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    color: Color = UI.Card,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val press: Modifier = when {
        onClick != null && onLongClick != null -> Modifier.combinedClickable(
            interactionSource = interaction,
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick
        )
        onClick != null -> Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick
        )
        else -> Modifier
    }
    Box(
        modifier = modifier
            .clip(shape)
            .then(press)
            .background(color, shape)
            .border(0.8.dp, UI.Hairline, shape),
        content = content
    )
}

/** Press feedback: a quick squeeze that springs back. */
@Composable
fun Modifier.pressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.9f
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val value by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 900f),
        label = "press"
    )
    return this.scale(value)
}

/** Plain white-on-dark text, used everywhere instead of Material's theme-dependent Text. */
@Composable
fun Text(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style,
        maxLines = maxLines,
        overflow = overflow
    )
}

/** Stable accent for an app without a loaded icon yet. */
fun labelAccent(label: String): Color {
    val palette = listOf(
        0xFF5A8DFF.toInt(),
        0xFF9B6BFF.toInt(),
        0xFF34D1C0.toInt(),
        0xFFFF8A65.toInt(),
        0xFFE05C8A.toInt(),
        0xFF4FC3F7.toInt()
    )
    val code = label.firstOrNull()?.code ?: 0
    return Color(palette[code % palette.size])
}
