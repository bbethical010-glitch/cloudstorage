package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AutoLaunchGuidance
import com.pratham.cloudstorage.BackgroundAccess

/** The phone's maker blocks starting after a restart unless "Auto launch" is allowed, and nobody said it is. */
internal fun autoLaunchToDo(context: android.content.Context): Boolean = AutoLaunchGuidance.currentFamily() != null && !AutoLaunchGuidance.isAcknowledged(context)

/** How to allow "Auto launch" on this phone. Android doesn't say whether it is on, so the person does. */
@Composable
fun AutoLaunchCardV2(family: AutoLaunchGuidance.Family, onAllowed: () -> Unit, modifier: Modifier = Modifier) {
    val copy = NoticeKind.AUTO_LAUNCH.problem()
    ProblemCard(
        copy = copy,
        problem = null,
        modifier = modifier.fillMaxWidth(),
        why = "${copy.why} ${AutoLaunchGuidance.steps(family)}",
        secondaryLabel = "It's on",
        onSecondary = onAllowed,
    )
}
