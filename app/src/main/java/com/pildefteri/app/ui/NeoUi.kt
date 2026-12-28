package com.pildefteri.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

internal object NeoColors {
    val StageTop = Color(0xFF1B0B45)
    val StageMid = Color(0xFF2B1060)
    val StageBottom = Color(0xFF0D0726)
    val Cream = Color(0xFFFFF7E6)
    val Lavender = Color(0xFFCDBDFF)
    val LavenderDim = Color(0xFFA99AD9)
    val Lime = Color(0xFFCFFF3A)
    val Mint = Color(0xFF7CFFCB)
    val Cyan = Color(0xFF4CE6FF)
    val Pink = Color(0xFFFF4FB8)
    val Tangerine = Color(0xFFFF9A3D)
    val Violet = Color(0xFF8A5CFF)
    val Ink = Color(0xFF140A30)
    val CardTop = Color(0xFF2A1A63)
    val CardBottom = Color(0xFF170D3E)
    val GlassBorder = Color(0x4DFFFFFF)
    val GlassBorderSoft = Color(0x29FFFFFF)
    val Track = Color(0x26FFFFFF)
    val ScreenOn = Color(0xFFFFC533)
    val AwakeOff = Color(0xFFFF5C9E)
    val DeepSleep = Color(0xFF5AE4FF)
    val Charging = Color(0xFFCFFF3A)
    val TileScreenTop = Color(0xFFFFD23F)
    val TileScreenBottom = Color(0xFFFF9F1C)
    val TileAwakeTop = Color(0xFFFF8FC1)
    val TileAwakeBottom = Color(0xFFFF4F8B)
    val TileSleepTop = Color(0xFF5AE4FF)
    val TileSleepBottom = Color(0xFF5B8CFF)
    val TileScreenText = Color(0xFF1B1000)
    val TileAwakeText = Color(0xFF240616)
    val TileSleepText = Color(0xFF06132E)
}

internal fun Modifier.neoGlass(
    shape: Shape = RoundedCornerShape(28.dp),
    top: Color = NeoColors.CardTop,
    bottom: Color = NeoColors.CardBottom,
): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(top, bottom)))
    .border(
        width = 1.dp,
        brush = Brush.linearGradient(
            listOf(
                NeoColors.GlassBorder,
                Color(0x338A5CFF),
                NeoColors.GlassBorderSoft,
            )
        ),
        shape = shape,
    )

@Composable
internal fun NeoBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(NeoColors.StageTop, NeoColors.StageMid, NeoColors.StageBottom),
                startY = 0f,
                endY = h,
            ),
            size = size,
        )
        fun glow(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                    center = Offset(cx, cy),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
        }
        glow(w * 0.94f, h * 0.10f, w * 0.62f, NeoColors.Pink, 0.34f)
        glow(w * 0.02f, h * 0.32f, w * 0.60f, NeoColors.Cyan, 0.20f)
        glow(w * 0.96f, h * 0.62f, w * 0.60f, NeoColors.Violet, 0.30f)
        glow(w * 0.10f, h * 0.90f, w * 0.58f, NeoColors.Lime, 0.12f)

        val stars = listOf(
            floatArrayOf(0.07f, 0.045f, 8f),
            floatArrayOf(0.24f, 0.10f, 4.5f),
            floatArrayOf(0.60f, 0.052f, 6f),
            floatArrayOf(0.92f, 0.055f, 5f),
            floatArrayOf(0.905f, 0.235f, 8f),
            floatArrayOf(0.055f, 0.245f, 5f),
            floatArrayOf(0.10f, 0.44f, 4f),
            floatArrayOf(0.935f, 0.44f, 6f),
            floatArrayOf(0.80f, 0.70f, 5f),
            floatArrayOf(0.06f, 0.66f, 6f),
            floatArrayOf(0.42f, 0.80f, 4f),
        )
        val palette = listOf(NeoColors.Lime, NeoColors.Cyan, NeoColors.Pink, NeoColors.Cream, NeoColors.Tangerine)
        stars.forEachIndexed { index, s ->
            drawStar4(
                center = Offset(w * s[0], h * s[1]),
                radius = s[2].dp.toPx(),
                color = palette[index % palette.size].copy(alpha = 0.78f),
            )
        }
        val dots = listOf(
            0.15f to 0.075f, 0.40f to 0.04f, 0.72f to 0.09f, 0.84f to 0.16f,
            0.32f to 0.20f, 0.95f to 0.34f, 0.035f to 0.36f, 0.20f to 0.56f,
            0.90f to 0.56f, 0.72f to 0.78f, 0.26f to 0.74f,
        )
        dots.forEachIndexed { index, (fx, fy) ->
            drawCircle(
                color = palette[(index + 2) % palette.size].copy(alpha = 0.55f),
                radius = 1.7.dp.toPx(),
                center = Offset(w * fx, h * fy),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStar4(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val inner = radius * 0.16f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticBezierTo(center.x + inner, center.y - inner, center.x + radius, center.y)
        quadraticBezierTo(center.x + inner, center.y + inner, center.x, center.y + radius)
        quadraticBezierTo(center.x - inner, center.y + inner, center.x - radius, center.y)
        quadraticBezierTo(center.x - inner, center.y - inner, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}

/**
 * Glossy 3D-style battery buddy. Its fill follows the live battery level.
 */
@Composable
internal fun GummyBattery(
    levelPct: Int,
    charging: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = rememberMotionEnabled()
    val clamped = levelPct.coerceIn(0, 100)
    val fill by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = if (motion) spring(dampingRatio = 0.62f, stiffness = 140f) else snap(),
        label = "gummyFill",
    )
    val faceColor = if (clamped < 25) NeoColors.Cream else NeoColors.Ink
    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Battery buddy at $clamped%" + if (charging) ", charging" else ""
        },
    ) {
        val w = size.width
        val h = size.height
        val bodyLeft = w * 0.13f
        val bodyTop = h * 0.16f
        val bodyW = w * 0.74f
        val bodyH = h * 0.78f
        val capW = w * 0.30f
        val capH = h * 0.08f
        val corner = CornerRadius(bodyW * 0.34f, bodyW * 0.34f)
        val glowColor = if (charging) NeoColors.Lime else NeoColors.Cyan

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.56f),
                radius = w * 0.9f,
            ),
            radius = w * 0.9f,
            center = Offset(w * 0.5f, h * 0.56f),
        )
        // Cap
        drawRoundRect(
            color = Color(0xFF9BE03B),
            topLeft = Offset(w * 0.5f - capW / 2f, h * 0.035f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capH / 2f, capH / 2f),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.5f),
            topLeft = Offset(w * 0.5f - capW * 0.32f, h * 0.052f),
            size = Size(capW * 0.34f, capH * 0.30f),
            cornerRadius = CornerRadius(capH / 2f, capH / 2f),
        )
        // Empty glass body
        drawRoundRect(
            color = Color(0xFF241552),
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = corner,
        )
        val bodyPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = bodyLeft,
                    top = bodyTop,
                    right = bodyLeft + bodyW,
                    bottom = bodyTop + bodyH,
                    cornerRadius = corner,
                )
            )
        }
        clipPath(bodyPath) {
            val levelTop = bodyTop + bodyH * (1f - fill)
            val fillTop = levelTop
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(NeoColors.Cyan, NeoColors.Lime),
                    startY = fillTop,
                    endY = bodyTop + bodyH,
                ),
                topLeft = Offset(bodyLeft - 2f, fillTop),
                size = Size(bodyW + 4f, bodyTop + bodyH - fillTop + 4f),
            )
            drawRect(
                color = Color.White.copy(alpha = 0.34f),
                topLeft = Offset(bodyLeft, fillTop),
                size = Size(bodyW, 2.6.dp.toPx()),
            )
            // Glossy vertical highlight
            drawRoundRect(
                color = Color.White.copy(alpha = 0.34f),
                topLeft = Offset(bodyLeft + bodyW * 0.15f, bodyTop + bodyH * 0.11f),
                size = Size(bodyW * 0.15f, bodyH * 0.42f),
                cornerRadius = CornerRadius(bodyW * 0.075f, bodyW * 0.075f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.36f),
                radius = bodyW * 0.045f,
                center = Offset(bodyLeft + bodyW * 0.225f, bodyTop + bodyH * 0.61f),
            )
        }
        drawRoundRect(
            color = Color.White.copy(alpha = 0.26f),
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = corner,
            style = Stroke(width = 1.5.dp.toPx()),
        )
        // Face
        val eyeY = bodyTop + bodyH * 0.55f
        val eyeOffset = bodyW * 0.17f
        val eyeW = bodyW * 0.105f
        val eyeH = bodyW * 0.15f
        drawOval(
            color = faceColor,
            topLeft = Offset(w * 0.5f - eyeOffset - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, eyeH),
        )
        drawOval(
            color = faceColor,
            topLeft = Offset(w * 0.5f + eyeOffset - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, eyeH),
        )
        val highlight = if (clamped < 25) NeoColors.Ink else Color.White.copy(alpha = 0.9f)
        drawCircle(
            color = highlight,
            radius = eyeW * 0.24f,
            center = Offset(w * 0.5f - eyeOffset - eyeW * 0.12f, eyeY - eyeH * 0.16f),
        )
        drawCircle(
            color = highlight,
            radius = eyeW * 0.24f,
            center = Offset(w * 0.5f + eyeOffset - eyeW * 0.12f, eyeY - eyeH * 0.16f),
        )
        val smileWidth = bodyW * 0.11f
        val smileTop = eyeY + eyeH * 0.42f
        val smile = Path().apply {
            moveTo(w * 0.5f - smileWidth, smileTop)
            quadraticBezierTo(w * 0.5f, smileTop + smileWidth * 1.15f, w * 0.5f + smileWidth, smileTop)
        }
        drawPath(
            path = smile,
            color = faceColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
        )
        if (charging) {
            // Small lightning sticker on the cap
            val cx = w * 0.76f
            val cy = h * 0.11f
            val bolt = Path().apply {
                moveTo(cx + 1f, cy - 7.dp.toPx())
                lineTo(cx - 5.dp.toPx(), cy + 1.dp.toPx())
                lineTo(cx - 0.5.dp.toPx(), cy + 1.dp.toPx())
                lineTo(cx - 1.5.dp.toPx(), cy + 7.dp.toPx())
                lineTo(cx + 5.dp.toPx(), cy - 1.5.dp.toPx())
                lineTo(cx + 0.5.dp.toPx(), cy - 1.5.dp.toPx())
                close()
            }
            drawPath(bolt, NeoColors.Lime)
        }
    }
}

@Composable
internal fun NeoBoltIcon(modifier: Modifier = Modifier, color: Color = NeoColors.Ink) {
    Canvas(modifier = modifier.size(12.dp)) {
        val w = size.width
        val h = size.height
        val bolt = Path().apply {
            moveTo(w * 0.58f, 0f)
            lineTo(w * 0.16f, h * 0.56f)
            lineTo(w * 0.48f, h * 0.56f)
            lineTo(w * 0.40f, h)
            lineTo(w * 0.86f, h * 0.42f)
            lineTo(w * 0.54f, h * 0.42f)
            close()
        }
        drawPath(bolt, color)
    }
}
