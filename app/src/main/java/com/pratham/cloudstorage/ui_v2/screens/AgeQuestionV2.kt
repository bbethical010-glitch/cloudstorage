package com.pratham.cloudstorage.ui_v2.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.ProblemReporter
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCheckboxRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * Who the cloud is for, as the screens see it. Each answer is written down at once and returns false when it couldn't be.
 * Both steps have the same name in a report ("Setup"), so that a report never says who the cloud is for.
 */
class AgeAnswers(
    val state: SetupAgreement.State,
    /** The parent or guardian took their agreement back, and somebody wants to turn the cloud on again. */
    val askedAgain: Boolean = false,
    val onAdult: () -> Boolean = { true },
    val onUnder18: () -> Boolean = { true },
    val onParentAgrees: () -> Boolean = { true },
    val onWithdraw: () -> Boolean = { true },
    /** Leaves the question open: nothing starts, and nothing is sent. */
    val onLeave: () -> Unit = {},
) {
    val open: Boolean get() = state != SetupAgreement.State.ADULT && state != SetupAgreement.State.UNDER_18

    /** Asked over the app: once after the update, and after a withdrawal when the cloud is wanted again. Setup asks by itself. */
    val overTheApp: Boolean get() = open && (state != SetupAgreement.State.WITHDRAWN || askedAgain)

    companion object { val ANSWERED = AgeAnswers(SetupAgreement.State.ADULT) }
}

/** The question over an app that was set up before it was asked. The cloud stays as it is, on or off. */
@Composable
fun AgeQuestionV2(answers: AgeAnswers, modifier: Modifier = Modifier) {
    var parent by rememberSaveable { mutableStateOf(answers.state == SetupAgreement.State.NEEDS_PARENT) }
    BackHandler { if (parent) parent = false else answers.onLeave() }
    Column(
        modifier.fillMaxSize().background(GraphiteTheme.colors.bg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (parent) ParentStep(answers, onBack = { parent = false }, onNext = {})
        else AgeStep(answers, onAdult = {}, onUnder18 = { parent = true })
    }
}

@Composable
internal fun ColumnScope.AgeStep(answers: AgeAnswers, onAdult: () -> Unit, onUnder18: () -> Unit) {
    val c = GraphiteTheme.colors
    // Nothing is chosen in advance, also not after coming back.
    var under18 by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    Text("Who will use this cloud?", style = EnablitTypographyV2.headlineMedium, color = c.text, modifier = Modifier.semantics { heading() })
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AgeChoice("I'm 18 or older", under18 == false) { under18 = false }
        AgeChoice("Someone under 18", under18 == true) { under18 = true }
    }
    Text(
        "Every few hours this phone checks in with Enablit: its code, app and Android version, how much data was moved and, if notifications are on, a push token. " +
            "It never sends your files or their names, and for someone under 18 it doesn't check in at all.",
        style = EnablitTypographyV2.bodyMedium, color = c.text2
    )
    LegalLinks()
    if (failed) NotSaved()
    // Someone under 18 doesn't agree to the Terms here: their parent or guardian does, on the next step.
    GButton(if (under18 == true) "Go on with a parent or guardian" else AGREE, {
        val child = under18 == true
        failed = !(if (child) answers.onUnder18() else answers.onAdult())
        if (!failed) { if (child) onUnder18() else onAdult() }
    }, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, enabled = under18 != null, fullWidth = true)
    ReportByHand()
}

@Composable
private fun AgeChoice(label: String, chosen: Boolean, onChoose: () -> Unit) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(if (chosen) c.tintMustard else c.surface).border(GraphiteStroke.Emphasis, c.outline, shape)
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onChoose).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(22.dp).border(GraphiteStroke.Emphasis, c.outline, CircleShape), contentAlignment = Alignment.Center) {
            if (chosen) Box(Modifier.size(10.dp).background(c.outline, CircleShape))
        }
        Text(label, style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.weight(1f))
    }
}

/**
 * The parent's or guardian's part. It takes their word: two boxes and a button. **It does not verify who they are**, as Rule 10
 * of India's DPDP Rules 2025 describes it, so nothing may say that it does (docs/production/UNDER_18.md).
 */
@Composable
internal fun ColumnScope.ParentStep(answers: AgeAnswers, onBack: () -> Unit, onNext: () -> Unit) {
    val c = GraphiteTheme.colors
    var isParent by rememberSaveable { mutableStateOf(false) }
    var allows by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    Text("Ask your parent or guardian to do this part", style = EnablitTypographyV2.headlineMedium, color = c.text, modifier = Modifier.semantics { heading() })
    Text("Give them this phone. It goes on when they have agreed.", style = EnablitTypographyV2.bodyLarge, color = c.text2)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GCheckboxRow("I'm 18 or older, and I'm their parent or guardian", isParent, { isParent = it })
        GCheckboxRow("I allow them to use Enablit", allows, { allows = it })
    }
    Text(
        "This phone doesn't check in with us, and we get no phone model and no push token from it. While the cloud is on, our online service still uses " +
            "this phone's code and internet address to connect people to it. You can take this back at any time under More, Privacy.",
        style = EnablitTypographyV2.bodyMedium, color = c.text2
    )
    LegalLinks()
    if (failed) NotSaved()
    GButton(AGREE, { failed = !answers.onParentAgrees(); if (!failed) onNext() },
        style = GButtonStyle.Primary, icon = Lucide.ArrowRight, enabled = isParent && allows, fullWidth = true)
    GButton("Back", onBack, style = GButtonStyle.Tertiary, fullWidth = true)
    ReportByHand()
}

/** The question lies over More, where this is otherwise: whoever waits for a parent can still tell us that something is wrong. */
@Composable
private fun ReportByHand() = GTextLink("Report a problem", { ProblemReporter.ask(AppProblem("Written by hand", "MANUAL", ProblemKind.MANUAL)) })

@Composable
private fun LegalLinks() {
    val pages = rememberWebPages()
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        GTextLink("Privacy Policy", { pages.open("privacy") })
        GTextLink("Terms", { pages.open("terms") })
    }
    pages.missing?.let { NoBrowser(it) }
}

@Composable
private fun NotSaved() = ProblemText("That couldn't be saved. Try again.", AppProblem("Couldn't save your answer", "SETUP_SAVE"))

private const val AGREE = "Agree to the Terms and go on"
