package io.github.sudantha1.nexus.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

/**
 * Typography audited for complex Indic/Sinhala vowel diacritics and RTL scripts:
 * - includeFontPadding = true prevents clipping tall Sinhala ascenders/descenders
 * - TextDirection.Content dynamically adapts paragraph alignment per Unicode bidi rules
 */
private val UnicodeSafePlatformStyle = PlatformTextStyle(
    includeFontPadding = true,
)

private val SafeLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

val NexusTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 32.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 27.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        platformStyle = UnicodeSafePlatformStyle,
        lineHeightStyle = SafeLineHeightStyle,
        textDirection = TextDirection.Content,
    ),
)
