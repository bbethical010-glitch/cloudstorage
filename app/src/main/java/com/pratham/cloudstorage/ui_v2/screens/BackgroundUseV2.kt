package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.BackgroundUse
import com.pratham.cloudstorage.StoppedByPhone
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The stop by the phone that the person has not answered yet. */
@Composable
internal fun rememberPhoneStop(): MutableState<StoppedByPhone.Stop?> {
    val context = LocalContext.current
    val stop = remember { mutableStateOf<StoppedByPhone.Stop?>(null) }
    LaunchedEffect(Unit) { stop.value = withContext(Dispatchers.IO) { StoppedByPhone.find(context) } }
    return stop
}

/** Home, after the phone turned the cloud off: that it happened, when, and the way to stop it. [cloudOn]: it can be reached again. */
@Composable
internal fun StoppedByPhoneCardV2(stop: StoppedByPhone.Stop, cloudOn: Boolean, onKeepCloudOn: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val copy = (if (stop.again) NoticeKind.STOPPED_BY_PHONE_AGAIN else NoticeKind.STOPPED_BY_PHONE).problem()
    val at = remember(stop) { StoppedByPhone.whenItWas(context, stop.at) }
    ProblemCard(
        copy = copy,
        problem = AppProblem(copy.title, if (stop.again) "STOPPED_BY_PHONE_AGAIN" else "STOPPED_BY_PHONE", happenedAt = stop.at),
        modifier = modifier.fillMaxWidth(),
        why = if (stop.again) "It did this $at, although you said background use is set. Check that it still is, or report it so we can look into it."
            else "It did this $at to save battery. Nobody could reach your files until you opened Enablit." + if (cloudOn) " Your cloud is on again." else "",
        callbacks = FixCallbacks(onKeepCloudOn = onKeepCloudOn),
        secondaryLabel = "Not now",
        onSecondary = onNotNow,
    )
}

/** How to make the phone leave the cloud on, in the words of its own settings. [onDone]: the person says it is made. */
@Composable
fun BackgroundUsePage(onDone: () -> Unit, onBack: () -> Unit) = Page(MorePage.BackgroundUse, onBack) {
    val context = LocalContext.current
    val c = GraphiteTheme.colors
    Words("Your phone turns off apps that run for long. Tell it to leave Enablit alone. It takes about a minute.")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            step("Tap ", "Open Battery", " below"),
            step("Tap ", BackgroundUse.PAGE),
            step("Tap ", "Enablit"),
            step("Choose ", BackgroundUse.CHOICES.last()),
        ).forEachIndexed { index, text ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val shape = RoundedCornerShape(5.dp)
                Box(Modifier.sizeIn(minWidth = 28.dp, minHeight = 28.dp).clip(shape).background(c.tintMustard).border(GraphiteStroke.Emphasis, c.outline, shape), contentAlignment = Alignment.Center) {
                    Text("${index + 1}", style = EnablitTypographyV2.labelLarge, color = c.text)
                }
                Text(text, style = EnablitTypographyV2.bodyLarge, color = c.text, modifier = Modifier.weight(1f).padding(top = 2.dp))
            }
        }
    }
    PhonesOwnPage()
    Words("Enablit may use a little more battery. The words can differ a little from phone to phone.")
    Spacer(Modifier.height(4.dp))
    GButton("Open Battery", { BackgroundUse.openBattery(context) }, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.ExternalLink, fullWidth = true)
    GButton("I've done this", { BackgroundUse.made(context); onDone() }, style = GButtonStyle.Tertiary, fullWidth = true)
}

private fun step(before: String, name: String, after: String = ""): AnnotatedString = buildAnnotatedString {
    append(before); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(name) }; append(after)
}

/** A picture of the page to look for. Nothing in it can be pressed. */
@Composable
private fun PhonesOwnPage() {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    val right = BackgroundUse.CHOICES.last()
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.borderStrong, shape).padding(12.dp)
            .clearAndSetSemantics { contentDescription = "Picture of your phone's page, with “$right” chosen" },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("On your phone it looks like this", style = EnablitTypographyV2.bodySmall, color = c.text2)
        BackgroundUse.CHOICES.forEach { choice ->
            val chosen = choice == right
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(16.dp).border(if (chosen) 5.dp else 1.5.dp, if (chosen) c.info else c.controlBorder, CircleShape))
                Text(choice, style = EnablitTypographyV2.bodyMedium, fontWeight = if (chosen) FontWeight.SemiBold else null, color = if (chosen) c.text else c.text2)
            }
        }
    }
}
