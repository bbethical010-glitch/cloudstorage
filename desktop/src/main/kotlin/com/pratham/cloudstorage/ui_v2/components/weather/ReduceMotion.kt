package com.pratham.cloudstorage.ui_v2.components.weather

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** Set once by the window, from the computer's own setting (see `app/SystemLook.kt`). */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** True when the system asks for less movement: "Reduce motion" on a Mac, "Animation effects" off on Windows. */
@Composable
fun rememberReduceMotion(): Boolean = LocalReduceMotion.current
