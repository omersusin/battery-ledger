package com.pildefteri.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pildefteri.app.R
import com.pildefteri.app.core.BatteryHealthSummary
import com.pildefteri.app.core.DeviceSnapshot
import com.pildefteri.app.core.HeatSummary
import com.pildefteri.app.core.PeriodAnalysis
import com.pildefteri.app.core.PeriodKind
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

internal object ShareCardRenderer {

    private const val W = 1080
    private const val H = 1350

    fun render(
        context: Context,
        snapshot: DeviceSnapshot,
        analysis: PeriodAnalysis?,
        health: BatteryHealthSummary,
        heat: HeatSummary,
    ): File? {
        return runCatching {
            val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val bg = Color.parseColor("#101826")
            val surface = Color.parseColor("#1B2538")
            val text = Color.parseColor("#EEF2F8")
            val secondary = Color.parseColor("#9FAEC4")
            val grid = Color.parseColor("#243049")
            canvas.drawColor(bg)

            val extra = context.resources.getFont(R.font.manrope_800)
            val bold = context.resources.getFont(R.font.manrope_700)
            val medium = context.resources.getFont(R.font.manrope_500)

            val card = Paint().apply {
                color = surface
                isAntiAlias = true
            }
            canvas.drawRoundRect(RectF(48f, 48f, W - 48f, H - 48f), 44f, 44f, card)

            val left = 108f
            val maxWidth = W - left * 2

            fun paint(size: Float, color: Int, typeface: Typeface): Paint = Paint().apply {
                this.color = color
                textSize = size
                this.typeface = typeface
                isAntiAlias = true
            }

            val titlePaint = paint(34f, secondary, bold)
            canvas.drawText("BATTERY LEDGER", left, 150f, titlePaint)

            val headlinePaint = paint(66f, text, extra)
            var y = 250f
            y = drawWrapped(canvas, headlineText(analysis), headlinePaint, left, y, maxWidth, 80f) + 8f

            val secondaryPaint = paint(34f, secondary, medium)
            y = drawWrapped(canvas, secondaryText(analysis), secondaryPaint, left, y, maxWidth, 46f) + 14f

            val divider = Paint().apply {
                color = grid
                strokeWidth = 2f
            }
            y += 12f
            canvas.drawLine(left, y, W - left, y, divider)
            y += 54f

            val stateLabel = paint(32f, secondary, bold)
            val stateValue = paint(42f, text, extra)
            val states = listOf(
                Triple("Screen on", analysis?.screenOnMs, Color.parseColor("#FFB547")),
                Triple("Awake, screen off", analysis?.awakeScreenOffMs, Color.parseColor("#FF6B6B")),
                Triple("Deep sleep", analysis?.deepSleepMs, Color.parseColor("#6C8CFF")),
            )
            for ((label, ms, color) in states) {
                val swatch = Paint().apply {
                    this.color = color
                    isAntiAlias = true
                }
                canvas.drawRoundRect(RectF(left, y - 28f, left + 26f, y - 2f), 5f, 5f, swatch)
                canvas.drawText(label, left + 44f, y, stateLabel)
                canvas.drawText(formatDuration(ms), W - left - stateValue.measureText(formatDuration(ms)), y, stateValue)
                y += 70f
            }

            y += 10f
            val top = analysis?.takeIf { it.appsKnown }?.topApps?.firstOrNull()
            if (top != null) {
                val topPaint = paint(32f, text, bold)
                val topText = "Top estimated app: ${appLabel(context, top.uid)} ${top.percent}%"
                y = drawWrapped(canvas, topText, topPaint, left, y, maxWidth, 44f) + 8f
            }

            val facts = buildList {
                health.statusText?.let { add("Battery health: $it") }
                health.healthPct?.let { add("Capacity vs design: $it% (estimated)") }
                if (heat.periodMinC != null && heat.periodMaxC != null) {
                    add(
                        "Battery temperature in period: ${formatTemp(heat.periodMinC)} to ${formatTemp(heat.periodMaxC)}"
                    )
                }
            }
            val factPaint = paint(30f, secondary, medium)
            for (fact in facts.take(3)) {
                y = drawWrapped(canvas, fact, factPaint, left, y, maxWidth, 42f) + 4f
            }

            val footer = paint(26f, secondary, medium)
            val footerText = "Generated on this phone from battery history"
            canvas.drawText(footerText, left, H - 96f, footer)

            val file = File(context.cacheDir, "share_card.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            file
        }.getOrNull()
    }

    private fun drawWrapped(
        canvas: Canvas,
        text: String,
        paint: Paint,
        x: Float,
        y: Float,
        maxWidth: Float,
        lineHeight: Float,
    ): Float {
        val words = text.split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return y
        var line = ""
        var cy = y
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line, x, cy, paint)
                cy += lineHeight
                line = word
            } else {
                line = candidate
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line, x, cy, paint)
            cy += lineHeight
        }
        return cy
    }

    private fun formatDuration(ms: Long?): String {
        if (ms == null || ms < 0L) return "Unknown"
        if (ms < 60_000L) {
            val seconds = ms / 1000L
            return if (seconds <= 0L) "0m" else "${seconds}s"
        }
        val totalMinutes = ms / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${minutes}m"
            else -> "${minutes}m"
        }
    }

    private fun formatTemp(value: Double?): String {
        if (value == null) return "Unknown"
        return "%.1f°C".format(Locale.US, value)
    }
}
