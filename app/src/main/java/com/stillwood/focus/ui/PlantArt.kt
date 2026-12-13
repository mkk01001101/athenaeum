package com.stillwood.focus.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.stillwood.focus.data.MAX_STAGE
import com.stillwood.focus.data.Species
import com.stillwood.focus.data.growthToStage
import kotlin.math.roundToInt

/**
 * Plants are drawn from sprite images (drawable sp_<id>_<stage>, stage 1–6), each with its soft shadow baked in.
 * [SpriteData] says where in each image the plant meets the ground, so every stage stands on the same spot.
 */
object Sprites {
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun key(id: Int, stage: Int) = "${id}_${stage.coerceIn(1, MAX_STAGE)}"

    fun get(ctx: Context, id: Int, stage: Int): ImageBitmap? {
        val k = key(id, stage)
        cache.get(k)?.let { return it }
        val res = ctx.resources.getIdentifier("sp_$k", "drawable", ctx.packageName)
        if (res == 0) return null
        val bmp = BitmapFactory.decodeResource(ctx.resources, res, BitmapFactory.Options().apply { inScaled = false })
            ?.asImageBitmap() ?: return null
        cache.put(k, bmp)
        return bmp
    }

    fun island(ctx: Context): ImageBitmap {
        cache.get("island")?.let { return it }
        val res = ctx.resources.getIdentifier("island", "drawable", ctx.packageName)
        val bmp = BitmapFactory.decodeResource(ctx.resources, res, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap()
        cache.put("island", bmp)
        return bmp
    }
}

/** Withered plants turn a dry, faded sepia. */
private val WITHERED = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.36f, 0.62f, 0.15f, 0f, 0f,
            0.31f, 0.55f, 0.13f, 0f, 0f,
            0.24f, 0.42f, 0.10f, 0f, 0f,
            0f, 0f, 0f, 0.92f, 0f,
        )
    )
)

/** Where in a plant box the ground line sits (fraction of its height). */
const val GROUND = 0.95f

/** How big each stage is next to the fully grown (stage 6) plant, so a plant visibly grows with age. */
private val STAGE_SIZE = floatArrayOf(0.36f, 0.48f, 0.59f, 0.69f, 0.78f, 0.86f)

/**
 * Draws one sprite into the box at [topLeft]/[box], centred and standing on the box's ground line. Its size follows its
 * stage: a fully grown plant fills about 88% of the box (by height, or by width for wide plants), younger stages a
 * steadily smaller share, whatever size they were drawn at on the sheet.
 */
fun DrawScope.drawSprite(bmp: ImageBitmap, key: String, withered: Boolean, topLeft: Offset = Offset.Zero, box: Size = size, alpha: Float = 1f) {
    val a = SpriteData.anchors[key] ?: return
    val stage = key.substringAfter('_').toIntOrNull()?.coerceIn(1, MAX_STAGE) ?: MAX_STAGE
    val plantSize = maxOf(a[5].toFloat(), a[4] * 0.8f)
    val scale = STAGE_SIZE[stage - 1] * minOf(box.height, box.width * 1.1f) * 0.88f / plantSize
    val w = a[0] * scale
    val h = a[1] * scale
    val x = topLeft.x + box.width / 2 - a[2] * scale
    val y = topLeft.y + box.height * GROUND - a[3] * scale
    drawImage(
        bmp, IntOffset.Zero, IntSize(bmp.width, bmp.height),
        IntOffset(x.roundToInt(), y.roundToInt()), IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
        alpha = alpha, colorFilter = if (withered) WITHERED else null, filterQuality = FilterQuality.High,
    )
}

/** A plant at a growth stage (1 sprout … 6 ancient), standing on the bottom of [modifier]'s box. */
@Composable
fun PlantSprite(sp: Species, stage: Int, withered: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val st = stage.coerceIn(1, MAX_STAGE)
    val bmp = remember(sp.id, st) { Sprites.get(ctx, sp.id, st) }
    Canvas(modifier) { if (bmp != null) drawSprite(bmp, Sprites.key(sp.id, st), withered) }
}

/** Same as [PlantSprite]; [ground] is kept for older call sites (sprites carry their own soil and shadow). */
@Composable
fun StagePlant(sp: Species, stage: Int, withered: Boolean, modifier: Modifier, ground: Boolean = true) =
    PlantSprite(sp, stage, withered, modifier)

/** A plant at [growth] 0..1, shown as the growth stage it has reached (1.0 = fully grown). */
@Composable
fun PlantCanvas(sp: Species, growth: Float, withered: Boolean, modifier: Modifier, ground: Boolean = true, sparkle: Boolean = false) =
    PlantSprite(sp, growthToStage(growth), withered, modifier)
