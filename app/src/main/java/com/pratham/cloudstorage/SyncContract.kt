package com.pratham.cloudstorage

/** Hashes and decisions used by the local source-authoritative sync engine. */
data class SyncFingerprint(val sha256: String, val size: Long)

data class SyncSnapshotRecord(
    val source: SyncFingerprint,
    val destination: SyncFingerprint
)

enum class SyncOperationType { COPY, DELETE }

data class SyncOperation(val type: SyncOperationType, val path: String)

enum class SyncDecisionType { NOOP, COPY, DELETE, CONFLICT }

data class SyncDecision(val type: SyncDecisionType, val path: String)

data class SyncPlan(
    val decisions: List<SyncDecision>,
    val operations: List<SyncOperation>,
    val conflicts: List<String>
) {
    val isConflict: Boolean get() = conflicts.isNotEmpty()
}

/**
 * Source-authoritative, non-destructive planning.
 *
 * A destination is overwritten only when it is absent or still equals the last
 * destination recorded by a successful sync. A destination changed outside the
 * engine is a conflict, never an implicit overwrite. Deletion is issued only
 * for files previously synchronized and unchanged since that publication.
 */
object SyncPlanner {
    fun plan(
        source: Map<String, SyncFingerprint>,
        destination: Map<String, SyncFingerprint>,
        previous: Map<String, SyncSnapshotRecord>
    ): SyncPlan {
        val decisions = mutableListOf<SyncDecision>()
        val operations = mutableListOf<SyncOperation>()
        val conflicts = mutableListOf<String>()

        (source.keys + destination.keys + previous.keys).toSortedSet().forEach { path ->
            val sourceNow = source[path]
            val destinationNow = destination[path]
            val old = previous[path]
            when {
                sourceNow == null && old == null -> {
                    // Destination-only files were not created by this sync engine.
                    decisions += SyncDecision(SyncDecisionType.NOOP, path)
                }
                sourceNow == null && destinationNow == null -> {
                    decisions += SyncDecision(SyncDecisionType.NOOP, path)
                }
                sourceNow == null -> {
                    if (destinationNow == old?.destination) {
                        decisions += SyncDecision(SyncDecisionType.DELETE, path)
                        operations += SyncOperation(SyncOperationType.DELETE, path)
                    } else {
                        decisions += SyncDecision(SyncDecisionType.CONFLICT, path)
                        conflicts += path
                    }
                }
                destinationNow == sourceNow -> decisions += SyncDecision(SyncDecisionType.NOOP, path)
                destinationNow == null -> {
                    decisions += SyncDecision(SyncDecisionType.COPY, path)
                    operations += SyncOperation(SyncOperationType.COPY, path)
                }
                old == null -> {
                    decisions += SyncDecision(SyncDecisionType.CONFLICT, path)
                    conflicts += path
                }
                sourceNow != old.source && destinationNow == old.destination -> {
                    decisions += SyncDecision(SyncDecisionType.COPY, path)
                    operations += SyncOperation(SyncOperationType.COPY, path)
                }
                else -> {
                    decisions += SyncDecision(SyncDecisionType.CONFLICT, path)
                    conflicts += path
                }
            }
        }
        return SyncPlan(decisions, operations, conflicts)
    }
}
