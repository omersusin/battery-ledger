package com.pildefteri.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SetupBody = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Normal,
    fontSize = 14.sp, lineHeight = 20.sp,
)
private val SetupLabel = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 16.sp,
)
private val SetupCode = TextStyle(
    fontFamily = CzMono, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 18.sp,
)
private val SetupButton = TextStyle(
    fontFamily = CzText, fontWeight = FontWeight.SemiBold,
    fontSize = 15.sp, lineHeight = 20.sp,
)
private val SetupKicker = TextStyle(
    fontFamily = CzMono, fontWeight = FontWeight.Medium,
    fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.8.sp,
)

internal val SETUP_ADB_COMMANDS = listOf(
    "adb shell pm grant com.pildefteri.app android.permission.DUMP",
    "adb shell pm grant com.pildefteri.app android.permission.BATTERY_STATS",
    "adb shell pm grant com.pildefteri.app android.permission.PACKAGE_USAGE_STATS",
    "adb shell pm grant com.pildefteri.app android.permission.INTERACT_ACROSS_USERS",
    "adb shell appops set com.pildefteri.app GET_USAGE_STATS allow",
)

@Composable
internal fun SetupScreen(
    isRetrying: Boolean,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var copied by remember { mutableStateOf(false) }
    val commands = remember { SETUP_ADB_COMMANDS.joinToString("\n") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(CzColors.StageTop, CzColors.StageMid, CzColors.StageBot)
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(scroll)
                .padding(horizontal = 24.dp)
                .padding(top = 20.dp, bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LedgerBrandMark()
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "Battery Ledger",
                    style = CzType.Period.copy(color = CzColors.Cream),
                )
            }

            Spacer(Modifier.height(28.dp))
            BasicText(
                text = "SETUP",
                style = SetupKicker.copy(color = CzColors.Amber),
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = "Access needed",
                style = CzType.Headline.copy(color = CzColors.Cream),
            )
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = "Battery Ledger needs one way to read battery data. Pick the option that matches your phone.",
                style = SetupBody.copy(color = CzColors.StageSec),
            )

            Spacer(Modifier.height(24.dp))
            SetupOptionTile(
                title = "Root",
                tag = "KernelSU / Magisk",
                body = "Allow Battery Ledger in your root manager, then tap Retry.",
            )
            Spacer(Modifier.height(12.dp))
            SetupOptionTile(
                title = "Shizuku",
                tag = null,
                body = "Start Shizuku, then tap Retry.",
            )
            Spacer(Modifier.height(12.dp))
            AdbSetupTile(
                commands = commands,
                copied = copied,
                onCopy = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Battery Ledger ADB commands", commands))
                    copied = true
                },
            )

            Spacer(Modifier.height(24.dp))
            RetryButton(isRetrying = isRetrying, onRetry = onRetry)
            Spacer(Modifier.height(12.dp))
            BasicText(
                text = "If Retry does not work, force stop the app and open it again.",
                style = SetupLabel.copy(color = CzColors.StageSec),
            )
        }
    }
}

@Composable
private fun SetupOptionTile(
    title: String,
    tag: String?,
    body: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CzColors.PaperHi)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = title,
                style = CzType.RowTitle.copy(color = CzColors.Ink),
            )
            if (tag != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CzColors.Inset)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    BasicText(
                        text = tag,
                        style = SetupLabel.copy(color = CzColors.Secondary),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = body,
            style = SetupBody.copy(color = CzColors.Ink),
        )
    }
}

@Composable
private fun AdbSetupTile(
    commands: String,
    copied: Boolean,
    onCopy: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CzColors.PaperHi)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        BasicText(
            text = "Computer (ADB), one time",
            style = CzType.RowTitle.copy(color = CzColors.Ink),
        )
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CzColors.StageBot)
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            BasicText(
                text = commands,
                style = SetupCode.copy(color = CzColors.Cream),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CzColors.Amber)
                    .czPressAlpha(interaction, motion, 0.72f)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = onCopy,
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (copied) "Copied" else "Copy",
                    style = SetupButton.copy(color = CzColors.Ink),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            text = "Xiaomi/HyperOS: also enable USB debugging (Security settings).",
            style = SetupLabel.copy(color = CzColors.Secondary),
        )
    }
}

@Composable
private fun RetryButton(
    isRetrying: Boolean,
    onRetry: () -> Unit,
) {
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(50))
            .background(if (isRetrying) CzColors.AmberDeep else CzColors.Amber)
            .czPressAlpha(interaction, motion, 0.75f)
            .clickable(
                enabled = !isRetrying,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onRetry,
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = if (isRetrying) "Retrying…" else "Retry",
            style = SetupButton.copy(color = CzColors.Ink),
        )
    }
}

@Composable
internal fun LedgerBrandMark() {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = 1.55.dp.toPx()
        drawRoundRect(
            color = CzColors.Cream.copy(alpha = 0.86f),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(5.2.dp.toPx(), 5.2.dp.toPx()),
            style = Stroke(width = stroke),
        )
        drawRoundRect(
            color = CzColors.Amber,
            topLeft = Offset(4.2.dp.toPx(), 7.4.dp.toPx()),
            size = Size(9.0.dp.toPx() * 0.73f, 5.9.dp.toPx()),
            cornerRadius = CornerRadius(1.3.dp.toPx(), 1.3.dp.toPx()),
            style = Fill,
        )
    }
}
