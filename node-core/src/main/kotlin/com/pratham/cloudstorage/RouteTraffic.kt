package com.pratham.cloudstorage

/** The way data took between this device and a browser. */
enum class DataRoute { DIRECT, TURN, RELAY }

/** Bytes per route since the app was installed. The field names are the backend's (`backend/src/api/index.ts`). */
data class TrafficTotals(val direct: Long, val turn: Long, val relay: Long)

/**
 * Counts how much data took which route, so that the share that avoids the relay is measured and not guessed.
 * Amounts only: never a file's name, whose it is, or who asked for it.
 *
 * The totals only grow. The service works out each day's part from two of them, so a lost check-in loses nothing.
 */
class RouteTraffic(private val store: KeyValueStore? = null) {
    private var direct = store?.getLong(DIRECT, 0L) ?: 0L
    private var turn = store?.getLong(TURN, 0L) ?: 0L
    private var relay = store?.getLong(RELAY, 0L) ?: 0L
    private var unsaved = 0L

    @Synchronized fun add(route: DataRoute, bytes: Long) {
        if (bytes <= 0) return
        when (route) {
            DataRoute.DIRECT -> direct += bytes
            DataRoute.TURN -> turn += bytes
            DataRoute.RELAY -> relay += bytes
        }
        unsaved += bytes
        if (unsaved >= SAVE_EVERY_BYTES) save()
    }

    /** What to report. Zeros too: the service counts from the first totals it sees. */
    @Synchronized fun totals(): TrafficTotals {
        if (unsaved > 0) save()
        return TrafficTotals(direct, turn, relay)
    }

    /** The owner had this device's record deleted: what it counted goes too. */
    @Synchronized fun forget() {
        direct = 0; turn = 0; relay = 0
        save()
    }

    private fun save() {
        unsaved = 0
        store?.edit()?.putLong(DIRECT, direct)?.putLong(TURN, turn)?.putLong(RELAY, relay)?.apply()
    }

    companion object {
        private const val DIRECT = "traffic_direct_bytes"
        private const val TURN = "traffic_turn_bytes"
        private const val RELAY = "traffic_relay_bytes"
        /** What an app that is killed may lose. */
        internal const val SAVE_EVERY_BYTES = 16L * 1024 * 1024
    }
}

/**
 * Which route one browser's peer connection takes. It is only known a moment after the connection opens and can change
 * while it is open, so bytes from before it is known wait, and count as TURN if it never is: the share of direct data
 * must not look better than it is.
 */
class PeerRoute(private val traffic: RouteTraffic) {
    private var route: DataRoute? = null
    private var waiting = 0L

    @Synchronized fun known(now: DataRoute) {
        route = now
        traffic.add(now, waiting)
        waiting = 0
    }

    @Synchronized fun add(bytes: Long) {
        val now = route
        if (now == null) waiting += bytes else traffic.add(now, bytes)
    }

    @Synchronized fun closed() { if (route == null) known(DataRoute.TURN) }

    companion object {
        /** From the types of the two ends in use (`host`, `srflx`, `prflx`, `relay`); null when either is unknown. */
        fun of(localType: String?, remoteType: String?): DataRoute? = when {
            localType == "relay" || remoteType == "relay" -> DataRoute.TURN
            localType == null || remoteType == null -> null
            else -> DataRoute.DIRECT
        }
    }
}
