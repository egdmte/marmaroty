package com.avtgelt.marmaroty.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.avtgelt.marmaroty.R

val HaskoyFamily = FontFamily(
    Font(R.font.haskoy_regular, FontWeight.Normal),
    Font(R.font.haskoy_medium, FontWeight.Medium),
    Font(R.font.haskoy_semibold, FontWeight.SemiBold),
    Font(R.font.haskoy_bold, FontWeight.Bold)
)

val MarmarotyTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        color = TextWhite
    ),
    headlineMedium = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = TextWhite
    ),
    titleLarge = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = TextWhite
    ),
    titleMedium = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = TextWhite
    ),
    bodyLarge = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = TextWhite
    ),
    bodyMedium = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = TextMuted
    ),
    bodySmall = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = TextMuted
    ),
    labelLarge = TextStyle(
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = TextWhite
    )
)
