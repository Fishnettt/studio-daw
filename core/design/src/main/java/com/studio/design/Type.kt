package com.studio.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Wix Madefor Text (Google Fonts, SIL OFL) ships as static 400/500 TTFs under
// res/font. One family across
// the whole app keeps labels, timecode and body copy coherent.
val WixMadefor = FontFamily(
    Font(R.font.wix_madefor_text_regular, FontWeight.W400),
    Font(R.font.wix_madefor_text_medium, FontWeight.W500),
)

val StudioMono = FontFamily.Monospace

// Hardware-readout styles: monospaced numbers for position, BPM, values.
val StudioReadoutLarge = TextStyle(
    fontFamily = StudioMono,
    fontWeight = FontWeight.W500,
    fontSize = 24.sp,
    lineHeight = 28.sp,
    letterSpacing = 0.sp,
)
val StudioReadoutMedium = TextStyle(
    fontFamily = StudioMono,
    fontWeight = FontWeight.W500,
    fontSize = 15.sp,
    lineHeight = 18.sp,
    letterSpacing = 0.sp,
)
val StudioReadoutSmall = TextStyle(
    fontFamily = StudioMono,
    fontWeight = FontWeight.W400,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.sp,
)
val StudioSectionLabel = TextStyle(
    fontFamily = WixMadefor,
    fontWeight = FontWeight.W500,
    fontSize = 10.sp,
    lineHeight = 12.sp,
    letterSpacing = 1.4.sp,
)

// Colours are intentionally NOT baked into the text styles: StudioTheme and
// BrowserTheme supply LocalContentColor through their Surface, so the same
// typography works on the dark editor and on the light Project Browser.
private val Base = TextStyle(
    fontFamily = WixMadefor,
    fontWeight = FontWeight.W400,
)

private val Medium = Base.copy(fontWeight = FontWeight.W500)

val StudioTypography = Typography(
    displayLarge = Medium.copy(fontSize = 48.sp, lineHeight = 52.sp),
    displayMedium = Medium.copy(fontSize = 40.sp, lineHeight = 44.sp),
    displaySmall = Medium.copy(fontSize = 32.sp, lineHeight = 38.sp),
    headlineLarge = Medium.copy(fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = Medium.copy(fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = Medium.copy(fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = Medium.copy(fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = Medium.copy(fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = Medium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = Base.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = Base.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = Medium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = Medium.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = Medium.copy(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.2.sp),
)
