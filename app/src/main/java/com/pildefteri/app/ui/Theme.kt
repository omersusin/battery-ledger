package com.pildefteri.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pildefteri.app.R

/**
 * Battery Ledger visual language: warm paper, ink, electric lime.
 * State colors carry meaning everywhere: amber = screen on, coral = awake with screen off,
 * cobalt = deep sleep, green = charging.
 */
object PdColors {
    val Background = Color(0xFF0D0726)
    val Paper = Color(0xFFFFF7E6)
    val Surface = Color(0xFF1D1248)
    val Ink = Color(0xFF0B0522)
    val InkSoft = Color(0xFF241650)
    val ActiveTab = Color(0xFFCFFF3A)
    val Text = Color(0xFFFFF7E6)
    val Secondary = Color(0xFFC5B6EF)
    val TintedBox = Color(0xFF2A1B5C)
    val MutedBlock = Color(0xFF25194F)
    val Grid = Color(0xFF3A2B70)
    val OnInkMuted = Color(0xFFC9BCEB)

    val ScreenOn = Color(0xFFFFC533)
    val AwakeOff = Color(0xFFFF5C9E)
    val DeepSleep = Color(0xFF5AE4FF)
    val Charging = Color(0xFFCFFF3A)
}

object PdDimens {
    val screenHorizontal = 16.dp
    val screenTop = 10.dp
    val sectionGap = 16.dp
    val smallGap = 8.dp
    val tinyGap = 4.dp
    val buttonHeight = 48.dp
    val tabHeight = 64.dp
    val periodButtonRadius = 12.dp
    val tintedBoxRadius = 12.dp
    val graphHeight = 168.dp
    val graphGutterWidth = 36.dp
    val stripHeight = 10.dp
    val stateStripHeight = 4.dp
    val stateSquare = 8.dp
}

val PdDisplayFamily = FontFamily(
    Font(
        R.font.unbounded_variable,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(FontVariation.weight(900)),
    ),
    Font(
        R.font.unbounded_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
    Font(
        R.font.unbounded_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

val PdTextFamily = FontFamily(
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
    Font(
        R.font.instrument_sans_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
)

object PdType {
    // Display roles: Unbounded, used for the one hero number on a screen.
    val Hero = TextStyle(
        fontFamily = PdDisplayFamily,
        fontWeight = FontWeight.Black,
        fontSize = 72.sp,
        lineHeight = 78.sp,
        letterSpacing = (-1.5).sp,
    )
    val NightValue = TextStyle(
        fontFamily = PdDisplayFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp,
    )

    // Text roles: Instrument Sans.
    val HeroUnit = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
    )
    val Title = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.3).sp,
    )
    val SectionTitle = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    )
    val Body = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
    val BodyStrong = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
    val Caption = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    val CaptionStrong = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    val Period = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
    )

    // Legacy/other-screen roles, mapped onto the same two families.
    val Headline = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    )
    val OverviewHeadline = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
    )
    val Secondary = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val TintedBox = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val AxisLabel = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    )
    val ColumnTitle = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
    )
    val Duration = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    )
    val ColumnPercent = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
    )
    val AppName = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val AppPercent = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    )
    val Tab = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )
    val EmptyTitle = TextStyle(
        fontFamily = PdTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    )
}
