package com.stillwood.focus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A small gold coin with some depth: a darker rim showing beneath it, a shaded face with a raised inner ring, and a
 * glint of light at the top left.
 */
@Composable
fun CoinIcon(size: Dp = 14.dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    val d = this.size.minDimension
    val r = d * 0.46f
    val c = Offset(d / 2, d / 2 - d * 0.03f)
    // the coin's edge, seen just below the face
    drawCircle(Color(0xFFB4740A), r, c + Offset(0f, d * 0.06f))
    // face: bright at the top left, deeper gold towards the bottom right
    drawCircle(
        Brush.linearGradient(listOf(Color(0xFFFFE27A), Color(0xFFF7C12E), Color(0xFFE09A0C)), c - Offset(r, r), c + Offset(r, r)),
        r, c,
    )
    // raised inner ring: a shadowed groove with a light lip
    drawCircle(Color(0xFFC98508).copy(alpha = 0.75f), r * 0.68f, c + Offset(d * 0.015f, d * 0.02f), style = Stroke(d * 0.07f))
    drawCircle(Color(0xFFFFF0B0).copy(alpha = 0.8f), r * 0.68f, c - Offset(d * 0.012f, d * 0.015f), style = Stroke(d * 0.045f))
    // glint
    drawArc(Color.White.copy(alpha = 0.85f), 200f, 60f, false, c - Offset(r * 0.82f, r * 0.82f), Size(r * 1.64f, r * 1.64f),
        style = Stroke(d * 0.07f, cap = StrokeCap.Round))
}
