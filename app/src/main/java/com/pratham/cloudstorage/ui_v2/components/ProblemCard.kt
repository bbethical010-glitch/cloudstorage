package com.pratham.cloudstorage.ui_v2.components

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.pratham.cloudstorage.AutoLaunchGuidance
import com.pratham.cloudstorage.BackgroundAccess
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.copy.CopyLevel
import com.pratham.cloudstorage.ui_v2.copy.FixAction
import com.pratham.cloudstorage.ui_v2.copy.ProblemCopy

/**
 * In-app callbacks a fix may need. A fix whose handler is missing is not shown: P5 only offers buttons the app
 * can really perform.
 */
class FixCallbacks(
    val onRetry: (() -> Unit)? = null,
    val onChooseFolder: (() -> Unit)? = null,
    val onRestartCloud: (() -> Unit)? = null,
    val onOpenAdvancedSettings: (() -> Unit)? = null,
    val onUpdateApp: (() -> Unit)? = null,
    /** Opens the page about background use. */
    val onKeepCloudOn: (() -> Unit)? = null,
)

/** The real action behind each fix, or null when this screen cannot perform it. */
fun FixAction.handler(context: Context, callbacks: FixCallbacks, copyDetails: (() -> Unit)?): (() -> Unit)? = when (this) {
    FixAction.OPEN_WIFI -> { { context.openSetting(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
    FixAction.OPEN_DATE_TIME -> { { context.openSetting(Intent(Settings.ACTION_DATE_SETTINGS)) } }
    FixAction.GIVE_PERMISSION -> { { context.openSetting(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) } }
    FixAction.SEE_SPACE -> { { context.openSetting(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } }
    FixAction.ALLOW_NOTIFICATIONS -> { { context.openSetting(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) } }
    FixAction.KEEP_AWAKE, FixAction.OPEN_BATTERY -> { { BackgroundAccess.openSettings(context) } }
    FixAction.SHOW_AUTOLAUNCH -> { { AutoLaunchGuidance.openSettings(context) } }
    FixAction.KEEP_CLOUD_ON, FixAction.CHECK_BACKGROUND_USE -> callbacks.onKeepCloudOn
    FixAction.TRY_AGAIN -> callbacks.onRetry
    FixAction.CHOOSE_FOLDER -> callbacks.onChooseFolder
    FixAction.RESTART_CLOUD -> callbacks.onRestartCloud
    FixAction.CHECK_ADDRESS -> callbacks.onOpenAdvancedSettings
    FixAction.COPY_DETAILS -> copyDetails
    FixAction.UPDATE_APP -> callbacks.onUpdateApp
    FixAction.PICK_ANOTHER_NAME -> null // inline: the name field itself says what to do
}

private fun Context.openSetting(intent: Intent) {
    val launch = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { startActivity(launch) } catch (_: ActivityNotFoundException) {
        // Some phones lack a specific screen; the app's own settings page always exists.
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { DebugEventLogger.failure("OPEN_SETTINGS", it) }
    }
}

fun CopyLevel.toCardLevel(): GErrorLevel = when (this) {
    CopyLevel.Quiet -> GErrorLevel.Quiet
    CopyLevel.Nudge, CopyLevel.Inline -> GErrorLevel.Nudge
    CopyLevel.Stop -> GErrorLevel.Stop
}

/**
 * A problem in the approved P5 shape: title, one line of why, one real fix. Quiet problems show that the app is
 * fixing it itself. [details] (technical text) stays folded under "Details for support" and can be copied.
 */
@Composable
fun ProblemCard(
    copy: ProblemCopy,
    /** What to report; null only for a tip or a notice, where nothing went wrong. */
    problem: AppProblem?,
    modifier: Modifier = Modifier,
    title: String = copy.title,
    why: String = copy.why,
    details: String? = null,
    callbacks: FixCallbacks = FixCallbacks(),
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val copyDetails: (() -> Unit)? = details?.let { text -> { clipboard.setText(AnnotatedString("$title\n$why\n\n$text")) } }
    val fixHandler = copy.fix?.handler(context, callbacks, copyDetails)
    GErrorCard(
        level = copy.level.toCardLevel(),
        title = title,
        why = why,
        problem = problem,
        modifier = modifier,
        fixLabel = if (fixHandler != null) copy.fix.label else null,
        onFix = fixHandler,
        selfFixing = copy.level == CopyLevel.Quiet && fixHandler == null,
        supportDetails = details,
        onCopyDetails = if (copy.fix != FixAction.COPY_DETAILS) copyDetails else null,
        secondaryLabel = secondaryLabel,
        onSecondary = onSecondary,
    )
}
