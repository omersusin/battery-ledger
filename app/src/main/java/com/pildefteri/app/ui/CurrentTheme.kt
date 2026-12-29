package com.pildefteri.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pildefteri.app.R

/**
 * "Current" design direction: a deep evergreen live stage on top, a warm paper brief sheet below,
 * one amber signal colour, Familjen Grotesk for display/numbers, Onest for UI, DM Mono for data labels.
 */
internal object CzColors {
    val Ink = Color(0xFF14211C)
    val Paper = Color(0xFFF4F1E8)
    val PaperHi = Color(0xFFF8F5EE)
    val PaperLow = Color(0xFFF2EFE6)
    val Secondary = Color(0xFF526059)
    val Muted = Color(0xFF5D6B63)
    val AccentText = Color(0xFF7E4406)
    val Hair = Color(0xFFD9D3C4)
    val HairSoft = Color(0xFFE1DCCF)

    val StageTop = Color(0xFF13271F)
    val StageMid = Color(0xFF0F201A)
    val StageBot = Color(0xFF0A1713)
    val StageInk = Color(0xFF10211B)
    val Cream = Color(0xFFF5EFE1)
    val CreamWarm = Color(0xFFEADFC8)
    val StageSec = Color(0xFFA8B8AF)
    val StageDim = Color(0xFF93A79C)

    val Amber = Color(0xFFF5B95A)
    val AmberHi = Color(0xFFFFD27A)
    val AmberDeep = Color(0xFFE39A3B)
    val StateScreen = Color(0xFFE39A3B)
    val StateAwake = Color(0xFFCE7F6F)
    val StateDeep = Color(0xFF4F8C7F)
    val Inset = Color(0xFFECE6D8)
    val Track = Color(0xFFE4DED0)
    val NavInactive = Color(0xFF56635C)
    val Scrim = Color(0xD9040E0B)
    val Handle = Color(0xFFC9C2B2)
    val CloseCircle = Color(0xFFEAE4D6)
}

internal val CzDisplay = FontFamily(
    Font(
        R.font.familjen_grotesk,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        R.font.familjen_grotesk,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        R.font.familjen_grotesk,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(630)),
    ),
    Font(
        R.font.familjen_grotesk,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

internal val CzText = FontFamily(
    Font(
        R.font.onest,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(450)),
    ),
    Font(
        R.font.onest,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(520)),
    ),
    Font(
        R.font.onest,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(620)),
    ),
    Font(
        R.font.onest,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

internal val CzMono = FontFamily(
    Font(R.font.dm_mono_medium, weight = FontWeight.Medium),
)

internal object CzType {
    // stage
    val HeroNumber = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 76.sp, lineHeight = 78.sp, letterSpacing = (-1.8).sp,
    )
    val HeroUnit = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp, lineHeight = 38.sp, letterSpacing = (-0.6).sp,
    )
    val HeroMeta = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp,
    )
    val HeroSub = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Medium,
        fontSize = 10.8.sp, lineHeight = 14.sp,
    )
    val Kicker = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 9.1.sp, lineHeight = 12.sp, letterSpacing = 0.55.sp,
    )
    val Axis = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 11.sp, lineHeight = 14.sp,
    )
    val Readout = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 18.sp,
    )
    val ReadoutState = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 16.sp,
    )

    // paper
    val Period = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp, lineHeight = 20.sp,
    )
    val MonoSmall = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 9.6.sp, lineHeight = 12.sp,
    )
    val Headline = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 28.5.sp, lineHeight = 34.5.sp, letterSpacing = (-0.4).sp,
    )
    val Support = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Normal,
        fontSize = 12.6.sp, lineHeight = 17.sp,
    )
    val LegendLabel = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Medium,
        fontSize = 10.6.sp, lineHeight = 14.sp,
    )
    val LegendValue = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 14.8.sp, lineHeight = 18.sp,
    )
    val Footnote = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Normal,
        fontSize = 10.4.sp, lineHeight = 14.sp,
    )
    val Micro = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 8.6.sp, lineHeight = 11.sp, letterSpacing = 0.45.sp,
    )
    val RowTitle = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 18.8.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp,
    )
    val RowName = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.SemiBold,
        fontSize = 15.6.sp, lineHeight = 19.sp,
    )
    val RowSub = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Medium,
        fontSize = 11.6.sp, lineHeight = 15.sp,
    )
    val RowPercent = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 21.8.sp, lineHeight = 24.sp,
    )
    val TabLabel = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp, lineHeight = 13.sp,
    )
    val TabLabelIdle = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp, lineHeight = 13.sp,
    )

    // why sheet
    val WhyTitle = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 27.sp, lineHeight = 31.sp, letterSpacing = (-0.4).sp,
    )
    val WhyBig = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 47.sp, lineHeight = 50.sp, letterSpacing = (-1.0).sp,
    )
    val WhyMeta = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 24.sp,
    )
    val WhyRowLabel = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp, lineHeight = 17.sp,
    )
    val WhyRowValue = TextStyle(
        fontFamily = CzDisplay, fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp, lineHeight = 18.sp,
    )
    val SectionLabel = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 9.0.sp, lineHeight = 12.sp, letterSpacing = 0.55.sp,
    )
    val SectionLabelSmall = TextStyle(
        fontFamily = CzMono, fontWeight = FontWeight.Medium,
        fontSize = 8.1.sp, lineHeight = 11.sp, letterSpacing = 0.35.sp,
    )
    val CalloutTitle = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.SemiBold,
        fontSize = 12.2.sp, lineHeight = 15.sp,
    )
    val CalloutBody = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Normal,
        fontSize = 10.8.sp, lineHeight = 14.sp,
    )
    val Body = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.Normal,
        fontSize = 11.8.sp, lineHeight = 16.5.sp,
    )
    val Button = TextStyle(
        fontFamily = CzText, fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp, lineHeight = 18.sp,
    )
}
