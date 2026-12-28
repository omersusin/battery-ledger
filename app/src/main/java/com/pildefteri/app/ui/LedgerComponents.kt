package com.pildefteri.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogProperties
import com.pildefteri.app.core.PeriodKind

@Composable
internal fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
}

@Composable
internal fun rememberPressScale(
    interaction: MutableInteractionSource,
    motion: Boolean,
): Float {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = if (motion) {
            spring(dampingRatio = 0.55f, stiffness = 900f)
        } else {
            snap()
        },
        label = "pressScale",
    )
    return scale
}

@Composable
internal fun Modifier.pressScale(interaction: MutableInteractionSource, motion: Boolean): Modifier {
    val scale = rememberPressScale(interaction, motion)
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
internal fun BrandGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(22.dp)) {
        drawRoundRect(
            color = PdColors.Ink,
            cornerRadius = CornerRadius(6.5.dp.toPx(), 6.5.dp.toPx()),
        )
        val strokeWidth = 1.5.dp.toPx()
        drawRoundRect(
            color = PdColors.Paper,
            topLeft = Offset(size.width * 0.27f, size.height * 0.22f),
            size = Size(size.width * 0.46f, size.height * 0.58f),
            cornerRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx()),
            style = Stroke(width = strokeWidth),
        )
        drawRoundRect(
            color = PdColors.Paper,
            topLeft = Offset(size.width * 0.73f, size.height * 0.39f),
            size = Size(size.width * 0.09f, size.height * 0.24f),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
        val barLeft = size.width * 0.38f
        val barHeight = 1.9.dp.toPx()
        val barWidth = size.width * 0.24f
        val barRadius = CornerRadius(0.95.dp.toPx(), 0.95.dp.toPx())
        drawRoundRect(
            color = PdColors.ScreenOn,
            topLeft = Offset(barLeft, size.height * 0.33f),
            size = Size(barWidth, barHeight),
            cornerRadius = barRadius,
        )
        drawRoundRect(
            color = PdColors.AwakeOff,
            topLeft = Offset(barLeft, size.height * 0.49f),
            size = Size(barWidth, barHeight),
            cornerRadius = barRadius,
        )
        drawRoundRect(
            color = PdColors.DeepSleep,
            topLeft = Offset(barLeft, size.height * 0.65f),
            size = Size(barWidth, barHeight),
            cornerRadius = barRadius,
        )
    }
}

private val dockTabs = listOf(
    "ozet" to "Overview",
    "uygulamalar" to "Apps",
    "uyku" to "Sleep",
    "pil" to "Battery",
)

@Composable
internal fun LedgerDock(
    selectedTab: String,
    onSelect: (String) -> Unit,
) {
    val motion = rememberMotionEnabled()
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PdColors.Background)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
    ) {
        val dockShape = RoundedCornerShape(31.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .clip(dockShape)
                .background(Brush.verticalGradient(listOf(Color(0xFF2B1A64), Color(0xFF160D3B))))
                .border(
                    1.dp,
                    Brush.linearGradient(listOf(NeoColors.GlassBorder, Color(0x338A5CFF), NeoColors.GlassBorderSoft)),
                    dockShape,
                )
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((key, label) in dockTabs) {
                val selected = key == selectedTab
                val interaction = remember { MutableInteractionSource() }
                val bgBrush = if (selected) {
                    Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint))
                } else {
                    SolidColor(Color.Transparent)
                }
                val cutout = if (selected) Color(0xFFA8F58C) else Color(0xFF20144E)
                val fg = if (selected) NeoColors.Ink else NeoColors.Lavender
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .pressScale(interaction, motion)
                        .clip(RoundedCornerShape(26.dp))
                        .background(bgBrush)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(key)
                        }
                        .semantics { this.selected = selected },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 5.dp),
                    ) {
                        DockIcon(key = key, tint = fg, cutout = cutout)
                        Spacer(Modifier.height(1.dp))
                        BasicText(
                            text = label,
                            style = PdType.Tab.copy(color = fg),
                            maxLines = 1,
                            softWrap = false,
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 6.sp,
                                maxFontSize = 12.sp,
                                stepSize = 0.5.sp,
                            ),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockIcon(key: String, tint: Color, cutout: Color) {
    Canvas(modifier = Modifier.size(21.dp)) {
        val strokeWidth = 1.9.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (key) {
            "ozet" -> {
                drawArc(
                    color = tint,
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.08f, size.height * 0.14f),
                    size = Size(size.width * 0.84f, size.height * 0.84f),
                    style = stroke,
                )
                val cx = size.width / 2f
                val cy = size.height * 0.58f
                drawLine(
                    color = tint,
                    start = Offset(cx, cy),
                    end = Offset(cx + size.width * 0.23f, cy - size.height * 0.24f),
                    strokeWidth = 2.1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(color = tint, radius = 1.9.dp.toPx(), center = Offset(cx, cy))
            }
            "uygulamalar" -> {
                val s = size.width * 0.38f
                val gap = size.width * 0.12f
                val radius = CornerRadius(2.4.dp.toPx(), 2.4.dp.toPx())
                for (i in 0..1) {
                    for (j in 0..1) {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(i * (s + gap), j * (s + gap)),
                            size = Size(s, s),
                            cornerRadius = radius,
                        )
                    }
                }
            }
            "uyku" -> {
                drawCircle(
                    color = tint,
                    radius = size.width * 0.42f,
                    center = center,
                )
                drawCircle(
                    color = cutout,
                    radius = size.width * 0.35f,
                    center = Offset(center.x + size.width * 0.20f, center.y - size.height * 0.14f),
                )
            }
            "pil" -> {
                val bodyW = size.width * 0.72f
                val bodyH = size.height * 0.56f
                val left = size.width * 0.05f
                val top = (size.height - bodyH) / 2f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(left, top),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(left + bodyW + 1.2.dp.toPx(), top + bodyH * 0.3f),
                    size = Size(size.width * 0.11f, bodyH * 0.4f),
                    cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx()),
                )
                val barWidth = 2.6.dp.toPx()
                val barHeight = bodyH - 6.dp.toPx()
                val barTop = top + 3.dp.toPx()
                val barRadius = CornerRadius(1.3.dp.toPx(), 1.3.dp.toPx())
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(left + 4.4.dp.toPx(), barTop),
                    size = Size(barWidth, barHeight),
                    cornerRadius = barRadius,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(left + 8.6.dp.toPx(), barTop),
                    size = Size(barWidth, barHeight),
                    cornerRadius = barRadius,
                )
            }
        }
    }
}

@Composable
internal fun LedgerPeriodSwitch(
    selected: PeriodKind,
    onSelect: (PeriodKind) -> Unit,
) {
    val motion = rememberMotionEnabled()
    val haptics = LocalHapticFeedback.current
    val options = listOf(
        PeriodKind.UNPLUGGED to "Since unplugged",
        PeriodKind.FULL_CHARGE to "Full charge",
        PeriodKind.CUSTOM to "Custom",
    )
    val trackShape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(Color(0xFF201349))
            .border(
                1.dp,
                Brush.linearGradient(listOf(NeoColors.GlassBorder, Color(0x338A5CFF), NeoColors.GlassBorderSoft)),
                trackShape,
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((kind, label) in options) {
            val isSelected = kind == selected
            val interaction = remember { MutableInteractionSource() }
            val bgBrush = if (isSelected) {
                Brush.horizontalGradient(listOf(NeoColors.Lime, NeoColors.Mint))
            } else {
                SolidColor(Color.Transparent)
            }
            val fg = if (isSelected) NeoColors.Ink else NeoColors.Lavender
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .pressScale(interaction, motion)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bgBrush)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(kind)
                    }
                    .semantics { this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = label,
                    style = PdType.Period.copy(color = fg, textAlign = TextAlign.Center),
                    maxLines = 2,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 8.sp,
                        maxFontSize = 13.sp,
                        stepSize = 1.sp,
                    ),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
internal fun LedgerSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (!visible) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF05020F).copy(alpha = 0.74f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .clip(sheetShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF28175F), Color(0xFF120A30))))
                    .border(
                        1.dp,
                        Brush.verticalGradient(listOf(NeoColors.GlassBorder, Color(0x228A5CFF))),
                        sheetShape,
                    )
                    .pointerInput(Unit) {
                        detectTapGestures {}
                    }
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 42.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.36f)),
                    )
                }
                content()
            }
        }
    }
}

