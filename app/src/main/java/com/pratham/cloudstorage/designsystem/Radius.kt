package com.pratham.cloudstorage.designsystem

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Easy Storage Cloud Design System Border Radius
 * Matches the values in /src/design-system/tokens.css
 */
object Radius {
    /** Radius Scale */
    val None = 0.dp
    val XS = 2.dp   // --radius-xs: 2px
    val SM = 4.dp   // --radius-sm: 4px
    val MD = 6.dp   // --radius-md: 6px
    val LG = 8.dp   // --radius-lg: 8px
    val XL = 10.dp  // --radius-xl: 10px
    val XXL = 12.dp // --radius-2xl: 12px
    val XXXL = 16.dp // --radius-3xl: 16px
    val XXXXL = 20.dp // --radius-4xl: 20px
    val XXXXXL = 24.dp // --radius-5xl: 24px
    val XXXXXXL = 28.dp // --radius-6xl: 28px
    val Full = 9999.dp // --radius-full: 9999px

    // Convenience properties for common values
    val xxs = XS
    val xs = SM
    val sm = MD
    val md = LG
    val lg = XL
    val xl = XXL
    val xxl = XXXL
    val xxxl = XXXXL
    val xxxxxl = XXXXXL
    val xxxxxxl = XXXXXXL
}

/**
 * Shapes based on the radius tokens
 */
object Shape {
    val None = RoundedCornerShape(Radius.None)
    val XS = RoundedCornerShape(Radius.XS)
    val SM = RoundedCornerShape(Radius.SM)
    val MD = RoundedCornerShape(Radius.MD)
    val LG = RoundedCornerShape(Radius.LG)
    val XL = RoundedCornerShape(Radius.XL)
    val XXL = RoundedCornerShape(Radius.XXL)
    val XXXL = RoundedCornerShape(Radius.XXXL)
    val XXXXL = RoundedCornerShape(Radius.XXXXL)
    val XXXXXL = RoundedCornerShape(Radius.XXXXXL)
    val XXXXXXL = RoundedCornerShape(Radius.XXXXXXL)
    val Full = RoundedCornerShape(Radius.Full)
}