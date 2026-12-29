package com.pildefteri.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class CzGlyph {
    Home, Apps, Sleep, Battery, Settings, ChevronRight, ChevronDown, Close, ArrowRight, Bolt,
}

/** Soft press feedback for tappable rows and buttons: no layout shift, no Material ripple needed. */
@Composable
internal fun Modifier.czPressAlpha(
    interaction: MutableInteractionSource,
    motion: Boolean,
    floor: Float = 0.62f,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (pressed) floor else 1f,
        animationSpec = if (motion) tween(90) else snap(),
        label = "czPressAlpha",
    )
    return this.graphicsLayer { this.alpha = alpha }
}

@Composable
internal fun CzIcon(
    glyph: CzGlyph,
    modifier: Modifier = Modifier.size(24.dp),
    tint: Color = CzColors.Ink,
    strokeUnits: Float = 2.0f,
    alpha: Float = 1f,
) {
    Canvas(modifier = modifier) {
        val side = min(size.width, size.height)
        val s = side / 24f
        val ox = (size.width - side) / 2f
        val oy = (size.height - side) / 2f
        fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
        val col = tint.copy(alpha = tint.alpha * alpha)
        val sw = strokeUnits * s
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            CzGlyph.Home -> {
                val path = Path().apply {
                    moveTo(ox + 4.2f * s, oy + 11.0f * s)
                    lineTo(ox + 12f * s, oy + 3.8f * s)
                    lineTo(ox + 19.8f * s, oy + 11.0f * s)
                    lineTo(ox + 19.8f * s, oy + 17.2f * s)
                    quadraticTo(ox + 19.8f * s, oy + 19.8f * s, ox + 17.2f * s, oy + 19.8f * s)
                    lineTo(ox + 6.8f * s, oy + 19.8f * s)
                    quadraticTo(ox + 4.2f * s, oy + 19.8f * s, ox + 4.2f * s, oy + 17.2f * s)
                    close()
                }
                drawPath(path, col, style = stroke)
                val door = Path().apply {
                    moveTo(ox + 10.0f * s, oy + 19.8f * s)
                    lineTo(ox + 10.0f * s, oy + 14.2f * s)
                    lineTo(ox + 14.0f * s, oy + 14.2f * s)
                    lineTo(ox + 14.0f * s, oy + 19.8f * s)
                }
                drawPath(door, col, style = stroke)
            }
            CzGlyph.Apps -> {
                val r = 1.8f * s
                for (sx in listOf(4.4f, 13.6f)) {
                    for (sy in listOf(4.4f, 13.6f)) {
                        drawRoundRect(
                            color = col,
                            topLeft = p(sx, sy),
                            size = Size(6.0f * s, 6.0f * s),
                            cornerRadius = CornerRadius(r, r),
                            style = stroke,
                        )
                    }
                }
            }
            CzGlyph.Sleep -> {
                val path = Path()
                val icx = 16.5f
                val icy = 7.5f
                val ir = 6.364f
                var first = true
                for (i in 0..30) {
                    val a = Math.toRadians(225.0 - 180.0 * i / 30.0)
                    val x = (icx + ir * cos(a)).toFloat()
                    val y = (icy + ir * sin(a)).toFloat()
                    if (first) { path.moveTo(ox + x * s, oy + y * s); first = false }
                    else path.lineTo(ox + x * s, oy + y * s)
                }
                for (i in 1..45) {
                    val a = Math.toRadians(270.0 * i / 45.0)
                    val x = (12.0 + 9.0 * cos(a)).toFloat()
                    val y = (12.0 + 9.0 * sin(a)).toFloat()
                    path.lineTo(ox + x * s, oy + y * s)
                }
                path.close()
                drawPath(path, col, style = stroke)
            }
            CzGlyph.Battery -> {
                val r = 2.5f * s
                drawRoundRect(
                    color = col,
                    topLeft = p(4.0f, 7.7f),
                    size = Size(14.6f * s, 8.4f * s),
                    cornerRadius = CornerRadius(r, r),
                    style = stroke,
                )
                drawLine(col, p(20.0f, 10.65f), p(20.0f, 13.35f), strokeWidth = sw, cap = StrokeCap.Round)
                drawRoundRect(
                    color = col,
                    topLeft = p(6.6f, 10.5f),
                    size = Size(6.2f * 0.73f * s, 3.0f * s),
                    cornerRadius = CornerRadius(1.5f * s, 1.5f * s),
                    style = Fill,
                )
            }
            CzGlyph.Settings -> {
                val rows = listOf(Triple(6.6f, 9.8f, -2.2f), Triple(12.0f, 15.4f, 3.4f), Triple(17.4f, 11.6f, -0.4f))
                for ((y, knob, dx) in rows) {
                    val kx = 12f + dx
                    drawLine(col, p(3.4f, y), p(kx - 2.8f, y), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(col, p(kx + 2.8f, y), p(20.6f, y), strokeWidth = sw, cap = StrokeCap.Round)
                    drawCircle(col, 2.5f * s, p(kx, y))
                }
            }
            CzGlyph.ChevronRight -> {
                val path = Path().apply {
                    moveTo(ox + 9.2f * s, oy + 6.4f * s)
                    lineTo(ox + 14.8f * s, oy + 12f * s)
                    lineTo(ox + 9.2f * s, oy + 17.6f * s)
                }
                drawPath(path, col, style = stroke)
            }
            CzGlyph.ChevronDown -> {
                val path = Path().apply {
                    moveTo(ox + 6.4f * s, oy + 9.4f * s)
                    lineTo(ox + 12f * s, oy + 15f * s)
                    lineTo(ox + 17.6f * s, oy + 9.4f * s)
                }
                drawPath(path, col, style = stroke)
            }
            CzGlyph.Close -> {
                drawLine(col, p(6f, 6f), p(18f, 18f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(col, p(18f, 6f), p(6f, 18f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            CzGlyph.ArrowRight -> {
                drawLine(col, p(4.5f, 12f), p(19.5f, 12f), strokeWidth = sw, cap = StrokeCap.Round)
                val head = Path().apply {
                    moveTo(ox + 14.2f * s, oy + 6.8f * s)
                    lineTo(ox + 19.5f * s, oy + 12f * s)
                    lineTo(ox + 14.2f * s, oy + 17.2f * s)
                }
                drawPath(head, col, style = stroke)
            }
            CzGlyph.Bolt -> {
                val path = Path().apply {
                    moveTo(ox + 14.4f * s, oy + 2.6f * s)
                    lineTo(ox + 6.4f * s, oy + 13.5f * s)
                    lineTo(ox + 11.4f * s, oy + 13.5f * s)
                    lineTo(ox + 10.5f * s, oy + 21.2f * s)
                    lineTo(ox + 18.0f * s, oy + 10.4f * s)
                    lineTo(ox + 13.0f * s, oy + 10.4f * s)
                    close()
                }
                drawPath(path, col, style = Fill)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// App icons: real package icons (the icon-pack style is not decided yet)
// ---------------------------------------------------------------------------
private fun loadAppIconBitmap(context: Context, uid: Int, px: Int): ImageBitmap? {
    return runCatching {
        val pm = context.packageManager
        val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return null
        val drawable = pm.getApplicationIcon(pkg)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        drawable.setBounds(0, 0, px, px)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    }.getOrNull()
}

private val appIconCache = LruCache<String, ImageBitmap>(96)

@Composable
internal fun CurrentAppIcon(
    uid: Int,
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val px = with(density) { size.roundToPx() }.coerceAtLeast(1)
    val cacheKey = "$uid:$px"
    val bitmap by produceState<ImageBitmap?>(
        initialValue = appIconCache.get(cacheKey),
        uid,
        px,
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadAppIconBitmap(context, uid, px) }
            if (loaded != null) appIconCache.put(cacheKey, loaded)
            value = loaded
        }
    }
    val shape = RoundedCornerShape(size * 0.31f)
    val icon = bitmap
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Box(
            modifier = modifier.size(size).clip(shape).background(CzColors.Track),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = label.trim().take(1).uppercase(),
                style = CzType.RowSub.copy(color = CzColors.Ink, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
internal fun OtherAppsIcon(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.31f)).background(CzColors.Track),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * 0.44f)) {
            val r = this.size.minDimension * 0.105f
            val d = r * 2.35f
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            for (sx in listOf(-1f, 1f)) {
                for (sy in listOf(-1f, 1f)) {
                    drawCircle(
                        color = CzColors.Ink.copy(alpha = 0.86f),
                        radius = r,
                        center = Offset(cx + sx * d, cy + sy * d),
                    )
                }
            }
        }
    }
}
