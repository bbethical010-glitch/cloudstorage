package com.pratham.cloudstorage.designsystem

import androidx.compose.animation.core.tween

/**
 * Easy Storage Cloud Design System Transitions / Motion
 * Matches the values in /src/design-system/tokens.css
 */
object Motion {
    /** Transition Durations */
    const val Duration75 = 75L   // --duration-75: 75ms
    const val Duration100 = 100L // --duration-100: 100ms
    const val Duration150 = 150L // --duration-150: 150ms
    const val Duration200 = 200L // --duration-200: 200ms
    const val Duration300 = 300L // --duration-300: 300ms
    const val Duration500 = 500L // --duration-500: 500ms
    const val Duration700 = 700L // --duration-700: 700ms
    const val Duration1000 = 1000L // --duration-1000: 1000ms

    // Convenience properties for common values
    val ultraFast = Duration75
    val veryFast = Duration100
    val fast = Duration150
    val moderate = Duration200
    val slow = Duration300
    val slower = Duration500
    val verySlow = Duration700
    val ultraSlow = Duration1000

    /** Transition Easing (Cubic Bezier) */
    val EaseLinear = androidx.compose.animation.core.LinearEasing // --ease-linear: linear
    val EaseIn = androidx.compose.animation.core.FastOutSlowInEasing // --ease-in: cubic-bezier(0.4, 0, 1, 1)
    val EaseOut = androidx.compose.animation.core.LinearOutSlowInEasing // --ease-out: cubic-bezier(0, 0, 0.2, 1)
    val EaseInOut = androidx.compose.animation.core.FastOutLinearInEasing // --ease-in-out: cubic-bezier(0.4, 0, 0.2, 1)

    // Convenience properties for common values
    val linear = EaseLinear
}