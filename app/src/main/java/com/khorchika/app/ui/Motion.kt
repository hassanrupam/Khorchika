package com.khorchika.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.khorchika.app.format
import kotlin.math.hypot
import kotlin.math.roundToLong

/*
 * All movement in the app. Everything here runs once and then rests, so an idle screen costs no
 * battery, and it follows the system's "Remove animations" setting.
 */

/** Fast start, long soft landing. */
val Glide = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Gentle start for whole screens, whose first frames are the slowest to draw. */
val Settle = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

/** Waits until new content has been drawn, so its animation isn't spent on the frame that builds it. */
suspend fun awaitDrawn() = repeat(2) { withFrameNanos {} }

private const val ITEM_MILLIS = 560
private const val STAGGER_MILLIS = 65
private const val MAX_STAGGER = 7
private const val ENTRANCE_MILLIS = ITEM_MILLIS + STAGGER_MILLIS * MAX_STAGGER

typealias Entrance = Animatable<Float, AnimationVector1D>

/** Drives one screen's staggered entrance, the first time it is shown and once it is [ready]. */
@Composable
fun rememberEntrance(ready: Boolean = true): Entrance {
    var played by rememberSaveable { mutableStateOf(false) }
    val entrance = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(ready) {
        if (ready && !played) {
            awaitDrawn()
            entrance.animateTo(1f, tween(ENTRANCE_MILLIS, easing = LinearEasing))
            played = true
        }
    }
    return entrance
}

/** Rises into place as part of [entrance]; a higher [index] starts later. */
fun Modifier.rise(entrance: Entrance, index: Int): Modifier = graphicsLayer {
    val elapsed = entrance.value * ENTRANCE_MILLIS - index.coerceAtMost(MAX_STAGGER) * STAGGER_MILLIS
    val shown = Glide.transform((elapsed / ITEM_MILLIS).coerceIn(0f, 1f))
    alpha = shown
    translationY = (1f - shown) * 36.dp.toPx()
    scaleX = 0.96f + 0.04f * shown
    scaleY = scaleX
}

/** A list item that takes part in [entrance] and glides when items around it come and go. */
fun LazyListScope.risingItem(entrance: Entrance, index: Int, key: Any, content: @Composable ColumnScope.() -> Unit) =
    item(key) { Column(Modifier.animateItem().rise(entrance, index), content = content) }

/** Gives way slightly under the finger and springs back. */
fun Modifier.pressScale(source: InteractionSource, pressed: Float = 0.965f): Modifier = composed {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** An amount that counts to its new value. Screen readers only ever get the final one. */
@Composable
fun CountingAmount(minor: Long, style: TextStyle, color: Color = Color.Unspecified) {
    val currency = LocalCurrency.current
    var last by rememberSaveable { mutableStateOf(0L) }
    val from = remember(minor) { last }
    val progress = remember(minor) { Animatable(if (from == minor) 1f else 0f) }
    LaunchedEffect(minor) {
        awaitDrawn()
        progress.animateTo(1f, tween(1100, easing = Glide))
        last = minor
    }
    // Whole units while moving; flickering decimals would only be noise.
    val shown = if (progress.value == 1f) minor
    else ((from + (minor - from).toDouble() * progress.value) / 100).roundToLong() * 100
    Text(
        currency.format(shown),
        Modifier.clearAndSetSemantics { text = AnnotatedString(currency.format(minor)) },
        style = style,
        color = color,
        maxLines = 1,
    )
}

/**
 * Switches theme with a circle that opens from wherever the screen was last touched: a picture of
 * the old theme is laid over the new one and cut away.
 */
@Composable
fun ThemeReveal(dark: Boolean, content: @Composable (dark: Boolean) -> Unit) {
    var shown by remember { mutableStateOf(dark) }
    var old by remember { mutableStateOf<ImageBitmap?>(null) }
    val touch = remember { arrayOf(Offset.Zero) }
    val reveal = remember { Animatable(1f) }
    val layer = rememberGraphicsLayer()

    LaunchedEffect(dark) {
        if (dark == shown) return@LaunchedEffect
        try {
            old = layer.toImageBitmap()
            reveal.snapTo(0f)
            shown = dark
            // Let the new theme draw underneath first, so the opening frames aren't dropped.
            awaitDrawn()
            reveal.animateTo(1f, tween(750, easing = Settle))
        } finally {
            shown = dark
            old = null
        }
    }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture { touch[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
            }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                old?.let { picture ->
                    val centre = touch[0]
                    val reach = hypot(maxOf(centre.x, size.width - centre.x), maxOf(centre.y, size.height - centre.y))
                    val opening = Path().apply { addOval(Rect(centre, reach * reveal.value)) }
                    clipPath(opening, ClipOp.Difference) { drawImage(picture) }
                }
            },
    ) { content(shown) }
}
