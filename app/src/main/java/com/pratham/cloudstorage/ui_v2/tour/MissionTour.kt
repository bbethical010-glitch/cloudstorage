package com.pratham.cloudstorage.ui_v2.tour

import android.content.Context
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus

/** The four missions of the approved tour (flow.html T1–T6). Each one is ticked by a real event, never by a tap. */
enum class Mission(val title: String, val line: String) {
    TurnOn("Turn on your cloud", "Tap the moon above"),
    OpenOnLaptop("Open it on your laptop", "We'll give you a link"),
    SendFile("Send yourself a file", "From your laptop to your drive"),
    ShareSomething("Share something", "With a link that ends by itself"),
}

/**
 * Offer: someone who finished the old tour sees a one-time "Learn by doing" card.
 * Active: the checklist is on Home. Hidden: tucked away from its menu, still ticking.
 * Finished: all four done, "You know the basics!" is showing. Closed: gone until More → Get help.
 */
enum class TourStatus { Offer, Active, Hidden, Finished, Closed }

data class TourState(val status: TourStatus, val done: Set<Mission>, val startedAt: Long) {
    val next: Mission? get() = Mission.entries.firstOrNull { it !in done }
    val doneCount: Int get() = done.size
}

object MissionTour {
    val total = Mission.entries.size

    fun initial(stored: TourStatus?, done: Set<Mission>, startedAt: Long, finishedOldTour: Boolean) =
        TourState(stored ?: if (finishedOldTour) TourStatus.Offer else TourStatus.Active, if (stored == null) emptySet() else done, startedAt)

    /** Ticks missions from what really happened since the tour started. Offer and Closed track nothing. */
    fun observe(state: TourState, cloudRunning: Boolean, events: List<AuditEvent>): TourState {
        if (state.status != TourStatus.Active && state.status != TourStatus.Hidden) return state
        val done = state.done.toMutableSet()
        if (cloudRunning) done += Mission.TurnOn
        events.filter { it.status == AuditStatus.SUCCESS && it.timestamp >= state.startedAt }.forEach { event ->
            when (event.action) {
                AuditAction.LOGIN_SUCCESS -> done += Mission.OpenOnLaptop
                AuditAction.FILE_UPLOAD -> done += Mission.SendFile
                AuditAction.SHARE_CREATED -> done += Mission.ShareSomething
                else -> Unit
            }
        }
        val status = if (state.status == TourStatus.Active && done.size == total) TourStatus.Finished else state.status
        return state.copy(status = status, done = done)
    }

    /** Start (from the offer) or replay (More → Get help): a fresh checklist counting only new events. */
    fun start(now: Long) = TourState(TourStatus.Active, emptySet(), now)
    fun hide(state: TourState) = state.copy(status = TourStatus.Hidden)
    fun resume(state: TourState) = state.copy(status = if (state.done.size == total) TourStatus.Finished else TourStatus.Active)
    fun close(state: TourState) = state.copy(status = TourStatus.Closed)

    /** Which mission just completed, if any: drives the "Your laptop is in!" moment. */
    fun newlyDone(before: TourState, after: TourState): Set<Mission> = after.done - before.done
}

/** Keeps the tour across restarts (app prefs, no personal data: only statuses and mission names). */
class MissionTourStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(finishedOldTour: Boolean): TourState {
        val stored = prefs.getString(KEY_STATUS, null)?.let { name -> TourStatus.entries.firstOrNull { it.name == name } }
        val done = prefs.getStringSet(KEY_DONE, emptySet()).orEmpty().mapNotNull { name -> Mission.entries.firstOrNull { it.name == name } }.toSet()
        return MissionTour.initial(stored, done, prefs.getLong(KEY_STARTED, 0L), finishedOldTour)
    }

    fun write(state: TourState) {
        prefs.edit()
            .putString(KEY_STATUS, state.status.name)
            .putStringSet(KEY_DONE, state.done.map { it.name }.toSet())
            .putLong(KEY_STARTED, state.startedAt)
            .apply()
    }

    private companion object {
        const val PREFS = "mission_tour"
        const val KEY_STATUS = "status"
        const val KEY_DONE = "done"
        const val KEY_STARTED = "started_at"
    }
}
