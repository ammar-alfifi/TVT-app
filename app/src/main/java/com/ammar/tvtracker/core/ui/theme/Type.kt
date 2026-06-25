package com.ammar.tvtracker.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ammar.tvtracker.R

val Alexandria = FontFamily(
    Font(R.font.alexandria_regular, FontWeight.Normal),
    Font(R.font.alexandria_regular, FontWeight.Light),
    Font(R.font.alexandria_regular, FontWeight.Medium),
    Font(R.font.alexandria_regular, FontWeight.SemiBold),
    Font(R.font.alexandria_regular, FontWeight.Bold),
    Font(R.font.alexandria_regular, FontWeight.ExtraBold),
    Font(R.font.alexandria_regular, FontWeight.Black),
)

val CinematiqueTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Black, fontSize = 48.sp,
        lineHeight = 55.sp, letterSpacing = (-1).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Black, fontSize = 44.sp,
        lineHeight = 51.sp, letterSpacing = (-1).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 28.sp,
        lineHeight = 35.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
        lineHeight = 21.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        lineHeight = 18.sp, letterSpacing = 0.5.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Medium, fontSize = 14.sp,
        lineHeight = 18.sp, letterSpacing = 0.5.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Normal, fontSize = 15.sp,
        lineHeight = 25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Normal, fontSize = 14.sp,
        lineHeight = 22.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Normal, fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 16.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.Light, fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Alexandria, fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
        lineHeight = 14.sp, letterSpacing = 1.sp,
    ),
)
