package com.pratham.cloudstorage

/**
 * Instant feedback for the Home "turn your cloud on/off" control. A tap shows Starting/Stopping on the next frame
 * instead of waiting for the service to report it. The service still decides: its reports replace the shown state,
 * and a tap the service never acts on falls back to the service's real state after [TIMEOUT_MS].
 */
object NodeToggleFeedback {
    const val TIMEOUT_MS = 10_000L

    /** What a tap shows at once: stopping when the cloud is on, starting otherwise. */
    fun pendingFor(isRunning: Boolean): NodeStatus = if (isRunning) NodeStatus.STOPPING else NodeStatus.STARTING

    /** The UI flags for a status, exactly as the service's own reports set them. */
    data class Flags(val starting: Boolean, val running: Boolean)

    fun flagsFor(status: NodeStatus) = Flags(
        starting = status == NodeStatus.STARTING || status == NodeStatus.STOPPING,
        running = status == NodeStatus.ACTIVE,
    )

    /**
     * After [TIMEOUT_MS]: the status to show instead, or null to leave it. Only a pending state still on screen
     * (the service never reported anything) is replaced, and only when the service is somewhere else.
     */
    fun resyncTo(shown: NodeStatus, pending: NodeStatus, actual: NodeStatus): NodeStatus? =
        if (shown == pending && actual != pending) actual else null
}
