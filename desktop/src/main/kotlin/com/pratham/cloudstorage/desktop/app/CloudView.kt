package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.desktop.drives.DriveState
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.desktop.host.Service

/*
 * What the window shows, decided here and nowhere else, from what is really going on. Pure: `CloudViewTest` goes
 * through the cases.
 */

/** The almost empty window while the cloud is off or waking up. */
sealed interface Stage {
    /** Right after setup: the first time it can be turned on. */
    object Ready : Stage
    object Resting : Stage
    object DriveAway : Stage
    object DriveRemoved : Stage
    /** Windows has one more step before the drive may be pulled out. */
    object AlmostRemoved : Stage
    object FolderGone : Stage
    object NotAllowed : Stage
    object NoInternet : Stage
    /** [gone]: asking again won't bring it back; only a new link helps. */
    data class NeedsKey(val gone: Boolean) : Stage
    object DidNotWork : Stage
    data class Waking(val step: Int, val slow: Boolean = false) : Stage
    object Awake : Stage
}

/** The weather card on Home while the cloud is on. */
enum class Face { ON, MOVING, RECONNECTING, NO_INTERNET, DRIVE_AWAY, FOLDER_GONE, REMOVED, ALMOST_REMOVED, NOT_ALLOWED,
    /** Decided by the operator of the service: a break for everyone, or this computer in particular. */
    PAUSED, BLOCKED,
    /** The cloud is off, and the person looks around the app. How the drive is then says [Stage]. */
    OFF;
    val driveHere: Boolean get() = this in setOf(ON, MOVING, RECONNECTING, NO_INTERNET, PAUSED, BLOCKED)
    val linkWorks: Boolean get() = this == ON || this == MOVING
}

/** Whether the start screen stands aside: the files of other devices can be open or on their way while this computer's own cloud goes off. */
fun staysInside(otherDeviceOpen: Boolean, moving: List<Moving>): Boolean = otherDeviceOpen || moving.any { it.other != null }

/** Why the last try to turn it on ended. */
enum class Trouble { KEY, KEY_GONE, FAILED }

fun restingStage(drive: DriveState?, eject: EjectResult?, trouble: Trouble?, waitingForInternet: Boolean, justSetUp: Boolean): Stage = when {
    trouble == Trouble.KEY || trouble == Trouble.KEY_GONE -> Stage.NeedsKey(trouble == Trouble.KEY_GONE)
    drive == DriveState.UNPLUGGED -> Stage.DriveAway
    drive == DriveState.EJECTED -> if (eject == EjectResult.RELEASED) Stage.AlmostRemoved else Stage.DriveRemoved
    drive == DriveState.FOLDER_MISSING -> Stage.FolderGone
    drive == DriveState.NOT_ALLOWED -> Stage.NotAllowed
    trouble == Trouble.FAILED -> Stage.DidNotWork
    waitingForInternet -> Stage.NoInternet
    justSetUp -> Stage.Ready
    else -> Stage.Resting
}

/** [network] is whether this computer has any connection at all: without that, the way to the internet can only be guessed at. */
fun faceOf(drive: DriveState?, eject: EjectResult?, network: Boolean, reachable: Boolean, moving: Boolean, service: Service = Service.OPEN): Face = when {
    drive == DriveState.NOT_ALLOWED -> Face.NOT_ALLOWED
    drive == DriveState.EJECTED -> if (eject == EjectResult.RELEASED) Face.ALMOST_REMOVED else Face.REMOVED
    drive == DriveState.UNPLUGGED -> Face.DRIVE_AWAY
    drive == DriveState.FOLDER_MISSING -> Face.FOLDER_GONE
    service == Service.BLOCKED -> Face.BLOCKED
    !network -> Face.NO_INTERNET
    service == Service.PAUSED -> Face.PAUSED
    !reachable -> Face.RECONNECTING
    moving -> Face.MOVING
    else -> Face.ON
}

/**
 * How long a new face has to last before it is shown, as on the phone and in the web console: during a transfer the
 * connection drops for a moment, and between two files nothing moves. What the person did or has to do shows at once.
 */
fun faceHoldMs(from: Face, to: Face): Long = when {
    from == Face.MOVING && to == Face.ON -> 3_000
    from.linkWorks && (to == Face.RECONNECTING || to == Face.NO_INTERNET) -> 5_000
    else -> 0
}
