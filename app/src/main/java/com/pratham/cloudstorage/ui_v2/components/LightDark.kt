package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode

/** Turns the app light or dark. Every tab has it in its first line, so there is no page for it. */
val LocalLightDark = compositionLocalOf<() -> Unit> { {} }

/** What one tap leads to. Ending up like the phone means following the phone again, so that its evening mode goes on working. */
internal fun otherLook(dark: Boolean, phoneIsDark: Boolean): ThemeMode = when { !dark == phoneIsDark -> ThemeMode.SYSTEM; dark -> ThemeMode.LIGHT; else -> ThemeMode.DARK }

@Composable
fun rememberLightDark(onSet: (ThemeMode) -> Unit): () -> Unit {
    val dark = GraphiteTheme.colors.isDark; val phone = isSystemInDarkTheme()
    return { onSet(otherLook(dark, phone)) }
}

@Composable
fun LightDarkButton(modifier: Modifier = Modifier) {
    val dark = GraphiteTheme.colors.isDark
    GIconButton(if (dark) Lucide.Sun else Lucide.Moon, if (dark) "Turn it light" else "Turn it dark", LocalLightDark.current, modifier)
}

/** The first line of a tab. */
@Composable
fun TabTitle(title: String, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = EnablitTypographyV2.headlineLarge, color = GraphiteTheme.colors.text, modifier = Modifier.weight(1f).semantics { heading() })
    LightDarkButton()
}
