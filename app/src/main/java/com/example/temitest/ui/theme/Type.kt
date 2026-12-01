package com.example.temitest.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.example.temitest.R

/**
 * Playpen Sans (Steph's pick), bundled in res/font so it works offline. It's a variable font;
 * Android 8+ uses the exact weights, older Android (temi) uses its regular weight.
 * Licence: SIL Open Font License, art/fonts/OFL.txt.
 */
@OptIn(ExperimentalTextApi::class)
val PlaypenSans = FontFamily(
    Font(R.font.playpen_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.playpen_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.playpen_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

private fun TextStyle.playpen() = copy(fontFamily = PlaypenSans)

/** Material's default styles, all in Playpen Sans. */
val Typography = Typography().run {
    Typography(
        displayLarge = displayLarge.playpen(), displayMedium = displayMedium.playpen(), displaySmall = displaySmall.playpen(),
        headlineLarge = headlineLarge.playpen(), headlineMedium = headlineMedium.playpen(), headlineSmall = headlineSmall.playpen(),
        titleLarge = titleLarge.playpen(), titleMedium = titleMedium.playpen(), titleSmall = titleSmall.playpen(),
        bodyLarge = bodyLarge.playpen(), bodyMedium = bodyMedium.playpen(), bodySmall = bodySmall.playpen(),
        labelLarge = labelLarge.playpen(), labelMedium = labelMedium.playpen(), labelSmall = labelSmall.playpen(),
    )
}
