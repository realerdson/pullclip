package com.pullclip.app.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pullclip.app.R

/** DM Sans, bundled as one variable font (res/font/dm_sans.ttf, SIL OFL 1.1, see licenses/). */
@OptIn(ExperimentalTextApi::class)
private fun dmSans(weight: FontWeight) = Font(
    resId = R.font.dm_sans,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val DmSans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map(::dmSans),
)

private fun TextStyle.dm(weight: FontWeight? = null) =
    copy(fontFamily = DmSans, fontWeight = weight ?: fontWeight)

internal val PullClipTypography = Typography().run {
    Typography(
        displayLarge = displayLarge.dm(),
        displayMedium = displayMedium.dm(),
        displaySmall = displaySmall.dm(),
        headlineLarge = headlineLarge.dm(FontWeight.Bold),
        headlineMedium = headlineMedium.dm(FontWeight.Bold),
        headlineSmall = headlineSmall.dm(FontWeight.Bold).copy(letterSpacing = (-0.3).sp),
        titleLarge = titleLarge.dm(FontWeight.SemiBold),
        titleMedium = titleMedium.dm(FontWeight.SemiBold),
        titleSmall = titleSmall.dm(FontWeight.SemiBold),
        bodyLarge = bodyLarge.dm(),
        bodyMedium = bodyMedium.dm(),
        bodySmall = bodySmall.dm(),
        labelLarge = labelLarge.dm(FontWeight.SemiBold),
        labelMedium = labelMedium.dm(FontWeight.Medium),
        labelSmall = labelSmall.dm(FontWeight.Medium),
    )
}

internal val SectionTitle = TextStyle(fontFamily = DmSans, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
