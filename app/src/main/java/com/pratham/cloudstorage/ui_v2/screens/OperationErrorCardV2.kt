package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.copy.failureTitle
import com.pratham.cloudstorage.ui_v2.copy.problem

/**
 * A failed operation in the P5 shape. Known causes use their approved wording; an unknown cause is titled by what
 * the person was doing. The original message stays under "Details for support".
 */
@Composable
fun OperationErrorCardV2(
    error: AndroidOperationErrorV2,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val copy = error.kind.problem()
    ProblemCard(
        copy = copy,
        modifier = modifier,
        title = if (error.kind == AndroidErrorKind.UNKNOWN) error.operation.failureTitle() else copy.title,
        details = error.message,
        callbacks = FixCallbacks(onRetry = onRetry),
        secondaryLabel = "Dismiss",
        onSecondary = onDismiss,
    )
}
