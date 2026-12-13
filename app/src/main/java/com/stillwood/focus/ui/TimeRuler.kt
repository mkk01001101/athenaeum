package com.stillwood.focus.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A ruler of minutes you drag left/right; one tick per [step] minutes, slightly taller every 15. Position 0 shows a
 * stopwatch icon. The whole area is draggable, but ticks are only drawn at [ticksAlpha] (the caller fades them in
 * while you scroll). [onScrolling] reports true when a drag starts and false once the ruler has settled.
 * Internally the position is measured in steps, not minutes.
 */
@Composable
fun TimeRuler(
    value: Int, max: Int, onValueChange: (Int) -> Unit, modifier: Modifier = Modifier, step: Int = 5,
    ticksAlpha: Float = 1f, tickY: Float = 0.5f, onScrolling: (Boolean) -> Unit = {}, onTap: (() -> Unit)? = null,
    spacingDp: androidx.compose.ui.unit.Dp = 9.dp, tickScale: Float = 1f,
) {
    val spacing = with(LocalDensity.current) { spacingDp.toPx() }
    val maxSteps = max / step
    val pos = remember { Animatable((value / step).toFloat()).apply { updateBounds(0f, maxSteps.toFloat()) } }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val scrolling by rememberUpdatedState(onScrolling)

    // Report whole steps as the ruler moves, with a light tick of haptics for each one.
    val onChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(pos) {
        var last = pos.value.roundToInt()
        snapshotFlow { pos.value.roundToInt() }.collect { m ->
            if (m != last) {
                last = m
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChange(m * step)
            }
        }
    }

    // Follow changes made elsewhere (e.g. the other ruler in the timer sheet) when this one isn't moving
    LaunchedEffect(value) {
        val target = (value / step).toFloat()
        if (!pos.isRunning && pos.value.roundToInt() != value / step) pos.snapTo(target)
    }

    // Track the finger position synchronously: launched snaps run later, so reading pos.value here would drop deltas.
    val dragPos = remember { floatArrayOf((value / step).toFloat()) }
    val drag = rememberDraggableState { delta ->
        dragPos[0] = (dragPos[0] - delta / spacing).coerceIn(0f, maxSteps.toFloat())
        val target = dragPos[0]
        scope.launch { pos.snapTo(target) }
    }

    Canvas(
        modifier.fillMaxWidth()
            .then(if (onTap != null) Modifier.pointerInput(Unit) { detectTapGestures { onTap() } } else Modifier)
            .draggable(
            drag, Orientation.Horizontal,
            onDragStarted = { pos.stop(); dragPos[0] = pos.value; scrolling(true) },
            onDragStopped = { velocity ->
                scope.launch {
                    pos.animateDecay(-velocity / spacing, exponentialDecay(frictionMultiplier = 2.5f))
                    pos.animateTo(pos.value.roundToInt().toFloat(), spring())
                    scrolling(false)
                }
            },
        )
    ) {
        if (ticksAlpha <= 0.01f) return@Canvas
        val cx = size.width / 2
        val baseY = size.height * tickY
        val half = (size.width / 2 / spacing).toInt() + 2
        val first = (pos.value - half).toInt().coerceAtLeast(0)
        val last = (pos.value + half).toInt().coerceAtMost(maxSteps)
        val push = (7.dp + 0.75.dp).toPx() * (1f - pos.value.coerceIn(0f, 1f))
        for (m in first..last) {
            // near 0 the ticks shuffle right to leave the centred stopwatch the same gap as between ticks
            val x = cx + (m - pos.value) * spacing + if (m > 0) push else 0f
            // fade towards the edges, and with the caller's alpha
            val a = (1.25f - 1.25f * abs(x - cx) / (size.width / 2)).coerceIn(0f, 1f) * ticksAlpha
            if (a <= 0f) continue
            if (m == 0) {
                // a small stopwatch; when centred it becomes the indicator
                val centred = pos.value < 0.5f
                val col = (if (centred) accent else tick).copy(alpha = a * (if (centred) 0.8f else 0.4f))
                val r = (if (centred) 7.dp else 5.5.dp).toPx()
                // off-centre, its right edge sits where tick 0 would be, so the gap to the first tick matches the
                // gap between ticks; it slides back to the middle as you reach 0, where it's the indicator
                val shift = (r + 0.75.dp.toPx()) * pos.value.coerceIn(0f, 1f)
                val sx = x - shift
                val c = Offset(sx, baseY)
                drawCircle(col, r, c, style = Stroke(1.5.dp.toPx()))
                drawLine(col, Offset(sx - 2.5.dp.toPx(), c.y - r - 2.5.dp.toPx()), Offset(sx + 2.5.dp.toPx(), c.y - r - 2.5.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(col, c, Offset(sx, c.y - r * 0.55f), 1.5.dp.toPx(), StrokeCap.Round)
                continue
            }
            val major = (m * step) % 15 == 0
            val end = m == maxSteps
            val len = (if (end) 16.dp else if (major) 11.dp else 6.dp).toPx() * tickScale
            drawLine(
                tick.copy(alpha = a * if (end) 0.6f else if (major) 0.45f else 0.25f),
                Offset(x, baseY - len / 2), Offset(x, baseY + len / 2),
                (if (end || major) 1.6.dp else 1.2.dp).toPx() * (1f + (tickScale - 1f) * 0.5f), StrokeCap.Round,
            )
        }
        // fixed centre indicator
        if (pos.value >= 0.5f) drawLine(accent.copy(alpha = 0.85f * ticksAlpha), Offset(cx, baseY - 10.dp.toPx() * tickScale), Offset(cx, baseY + 10.dp.toPx() * tickScale), 3.dp.toPx(), StrokeCap.Round)
    }
}
