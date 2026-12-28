package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.components.RECORD_NOT_DELETED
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
    modifier: Modifier = Modifier,
    onChooseFolder: (() -> Unit)? = null
) {
    val copy = error.kind.problem()
    val title = if (error.kind == AndroidErrorKind.UNKNOWN || error.why != null) error.operation.failureTitle() else copy.title
    ProblemCard(
        copy = copy,
        problem = if (error.operation == AndroidOperationV2.SERVICE_RECORD) RECORD_NOT_DELETED else AppProblem(title, listOfNotNull(error.operation, error.kind, error.cause).joinToString(" ")),
        modifier = modifier,
        title = title,
        why = error.why ?: copy.why,
        details = error.message,
        callbacks = FixCallbacks(onRetry = onRetry, onChooseFolder = onChooseFolder),
        secondaryLabel = "Dismiss",
        onSecondary = onDismiss,
    )
}
