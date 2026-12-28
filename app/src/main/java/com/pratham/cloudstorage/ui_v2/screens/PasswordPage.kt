package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.PasswordStrength
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.launch

/** How setting a new password went. */
sealed interface PasswordChanged {
    /** [publicFolderOff]: it was open to everyone and is closed now. */
    data class Yes(val publicFolderOff: Boolean = false) : PasswordChanged
    object WrongNow : PasswordChanged
    data class No(val problem: AppProblem) : PasswordChanged
}

/** What the owner can do about the password. [unlocked]: whoever holds the phone has just unlocked it, and needs no old password. */
class PasswordActions(
    val unlocked: Boolean = false,
    /** Asks for the phone's own fingerprint, face or PIN. */
    val unlock: () -> Unit = {},
    /** Forgets that it was unlocked. */
    val lock: () -> Unit = {},
    /** [now] is null after [unlock]. */
    val change: suspend (now: String?, next: String) -> PasswordChanged = { _, _ -> PasswordChanged.WrongNow },
)

/** A field for a password, with the eye that shows it. */
@Composable
internal fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean = true, error: String? = null, helper: String? = null, last: (() -> Unit)? = null) {
    var seen by remember { mutableStateOf(false) }
    GTextField(value, { onValueChange(it.take(1024)) }, label, enabled = enabled, error = error, helper = helper,
        visualTransformation = if (seen) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false, imeAction = if (last != null) ImeAction.Go else ImeAction.Next),
        keyboardActions = if (last != null) KeyboardActions(onGo = { last() }) else KeyboardActions.Default,
        trailing = { GIconButton(if (seen) Lucide.EyeOff else Lucide.Eye, "${if (seen) "Hide" else "Show"} ${label.replaceFirstChar(Char::lowercase)}", { seen = !seen }) })
}

/** Three bars, and in words how good the new password is. */
@Composable
internal fun StrengthMeter(password: String, name: String) {
    val c = GraphiteTheme.colors; val now = PasswordStrength.of(password, name); val shape = RoundedCornerShape(4.dp)
    val words = when (now) {
        PasswordStrength.TOO_SHORT -> if (password.isEmpty()) "At least ${PasswordStrength.LEAST} characters. Three or four words are easy to remember." else "Too short. At least ${PasswordStrength.LEAST} characters."
        PasswordStrength.WEAK -> "Easy to guess. Add a word or two."
        PasswordStrength.GOOD -> "Good. Longer is stronger."
        PasswordStrength.STRONG -> "Strong."
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { n -> Box(Modifier.weight(1f).height(8.dp).clip(shape).background(if (n < now.bars) (if (now.bars == 1) c.warning else c.success) else c.surface2).border(1.dp, c.outline, shape)) }
        }
        Text(words, style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

/** You and your password: whose cloud this is, a new password with the old one or without it, and starting over. */
@Composable
fun PasswordPage(owner: String?, password: PasswordActions, onStartOver: () -> Unit, onBack: () -> Unit) = Page(MorePage.Password, onBack) {
    val c = GraphiteTheme.colors
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf<PasswordChanged?>(null) }
    DisposableEffect(Unit) { onDispose { password.lock() } }
    val forgotten = password.unlocked

    GListCard {
        GListRow(owner ?: "You", "Owner of this cloud", leading = {
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.tintMustard).border(GraphiteStroke.Emphasis, c.outline, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Text((owner ?: "Y").trim().take(1).replaceFirstChar(Char::titlecase), style = EnablitTypographyV2.titleMedium, color = c.text)
            }
        })
    }

    val done = ended as? PasswordChanged.Yes
    if (done != null) GCard {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Your new password is set", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
            Text("Everyone was signed out. Sign in with the new one on your laptop and other phones." + if (done.publicFolderOff) " The public folder was switched off too. You can switch it on again under Sharing." else "",
                style = EnablitTypographyV2.bodyMedium, color = c.text2)
        }
    } else GCard {
        val short = next.isNotEmpty() && PasswordStrength.of(next) == PasswordStrength.TOO_SHORT
        val ready = !working && (forgotten || now.isNotEmpty()) && next.isNotEmpty() && !short && again == next
        fun change() {
            if (!ready) return
            working = true; ended = null
            scope.launch {
                try { ended = password.change(if (forgotten) null else now, next) } finally { working = false }
                if (ended is PasswordChanged.Yes) { now = ""; next = ""; again = "" }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (forgotten) "Set a new password" else "Change password", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
            if (!forgotten) PasswordField(now, { now = it; if (ended == PasswordChanged.WrongNow) ended = null }, "Password now", !working, error = if (ended == PasswordChanged.WrongNow) "That isn't the password you have now." else null)
            PasswordField(next, { next = it }, "New password", !working)
            StrengthMeter(next, owner.orEmpty())
            PasswordField(again, { again = it }, "New password again", !working, error = if (again.isNotEmpty() && again.length >= next.length && again != next) "These don't match yet." else null, last = ::change)
            Text("Everyone signs in again. Your files, your people and your link stay. Links to single files stop working.", style = EnablitTypographyV2.bodySmall, color = c.text2)
            (ended as? PasswordChanged.No)?.let { ProblemText("The new password wasn't saved. The old one still works. Try again in a moment.", it.problem) }
            GButton(if (working) "Changing…" else if (forgotten) "Set new password" else "Change password", ::change, Modifier.padding(end = 3.dp), style = GButtonStyle.Primary, enabled = ready, loading = working, fullWidth = true)
        }
    }

    GListCard {
        if (!forgotten && done == null) { GListRow("I forgot my password", "Unlock this phone to set a new one", icon = Lucide.KeyRound, onClick = { if (!working) password.unlock() }); GDivider() }
        GListRow("Start over", "Signs everyone out and removes them", icon = Lucide.RotateCcwKey, onClick = { if (!working) onStartOver() })
    }
}
