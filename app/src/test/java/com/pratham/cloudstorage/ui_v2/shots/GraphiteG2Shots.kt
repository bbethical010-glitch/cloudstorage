package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G2 Weather element, all nine states in their rest pose, both themes. Opt-in: -PgraphiteShots */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class GraphiteG2Shots {
    @get:org.junit.Rule val still = StillAnimations()

    @Test fun allStates() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g2/weather_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) {
                    Column(
                        Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            listOf(
                                com.pratham.cloudstorage.R.drawable.ic_stat_weather_on, com.pratham.cloudstorage.R.drawable.ic_stat_weather_local,
                                com.pratham.cloudstorage.R.drawable.ic_stat_weather_starting, com.pratham.cloudstorage.R.drawable.ic_stat_weather_waiting,
                                com.pratham.cloudstorage.R.drawable.ic_stat_weather_nofolder, com.pratham.cloudstorage.R.drawable.ic_stat_weather_needs,
                            ).forEach { id ->
                                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(id), null,
                                    tint = GraphiteTheme.colors.text, modifier = Modifier.padding(4.dp))
                            }
                        }
                        WeatherState.entries.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                row.forEach { s ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        WeatherElement(s, size = 112.dp, still = true)
                                        Text(s.title, style = EnablitTypographyV2.labelMedium, color = GraphiteTheme.colors.text)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
