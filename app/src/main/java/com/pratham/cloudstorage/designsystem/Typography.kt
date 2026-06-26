package com.pratham.cloudstorage.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp

/**
 * Easy Storage Cloud Design System Typography
 * Matches the values in /src/design-system/tokens.css
 */
@Immutable
object Typography {
    val fontFamilyPrimary: FontFamily = FontFamily.Default
    val fontFamilySecondary: FontFamily = FontFamily.Default

    val fontBody: FontFamily = fontFamilyPrimary

    val fontWeightLight: FontWeight = FontWeight(300)
    val fontWeightRegular: FontWeight = FontWeight.Normal
    val fontWeightMedium: FontWeight = FontWeight(500)
    val fontWeightSemiBold: FontWeight = FontWeight(600)
    val fontWeightBold: FontWeight = FontWeight.Bold

    val textXS: TextUnit = TextUnit(10f, TextUnitType.Sp)  // --text-xs: 10px
    val textSM: TextUnit = TextUnit(11f, TextUnitType.Sp) // --text-sm: 11px
    val textBase: TextUnit = TextUnit(14f, TextUnitType.Sp) // --text-base: 14px
    val textLG: TextUnit = TextUnit(16f, TextUnitType.Sp)   // --text-lg: 16px
    val textXL: TextUnit = TextUnit(18f, TextUnitType.Sp)   // --text-xl: 18px
    val text2XL: TextUnit = TextUnit(20f, TextUnitType.Sp)  // --text-2xl: 20px
    val text3XL: TextUnit = TextUnit(24f, TextUnitType.Sp)  // --text-3xl: 24px
    val text4XL: TextUnit = TextUnit(32f, TextUnitType.Sp)  // --text-4xl: 32px
    val text5XL: TextUnit = TextUnit(40f, TextUnitType.Sp)  // --text-5xl: 40px
    val text6XL: TextUnit = TextUnit(56f, TextUnitType.Sp)  // --text-6xl: 56px

    val leadingNone: TextUnit = TextUnit.Unspecified        // --leading-none: 1
    val leadingTight: TextUnit = TextUnit(1.25f, TextUnitType.Em) // --leading-tight: 1.25
    val leadingSnug: TextUnit = TextUnit(1.375f, TextUnitType.Em) // --leading-snug: 1.375
    val leadingNormal: TextUnit = TextUnit(1.5f, TextUnitType.Em) // --leading-normal: 1.5
    val leadingRelaxed: TextUnit = TextUnit(1.625f, TextUnitType.Em) // --leading-relaxed: 1.625
    val leadingLoose: TextUnit = TextUnit(2.0f, TextUnitType.Em)   // --leading-loose: 2

    val trackingTighter: TextUnit = TextUnit(-0.05f, TextUnitType.Em) // --tracking-tighter: -0.05em
    val trackingTight: TextUnit = TextUnit(-0.025f, TextUnitType.Em)  // --tracking-tight: -0.025em
    val trackingNormal: TextUnit = TextUnit(0f, TextUnitType.Em)      // --tracking-normal: 0
    val tracingWide: TextUnit = TextUnit(0.025f, TextUnitType.Em)    // --tracking-wide: 0.025em
    val trackingWider: TextUnit = TextUnit(0.05f, TextUnitType.Em)    // --tracking-wider: 0.05em
    val trackingWidest: TextUnit = TextUnit(0.1f, TextUnitType.Em)    // --tracking-widest: 0.1em
}