package com.pratham.cloudstorage

import java.io.IOException

/**
 * Who a cloud is for, and that the Terms were agreed to. Asked in setup, and once after the update in an app that was
 * already set up. The phone and the computer keep it the same way, in their own private settings.
 *
 * **It stays on the device.** The answer, its time and the version of the Terms are never put into a check-in, a log line,
 * a screen name or a problem report. Nothing here logs, and nothing that uses it may log what it says.
 *
 * **It does not verify anybody.** A parent or guardian ticks two boxes and taps a button. That is their word, not the
 * verifiable consent that Rule 10 of India's DPDP Rules 2025 describes, which needs reliable proof of the parent's identity
 * and age. So nothing in the apps, the docs or on the website may call it "verified". See docs/production/UNDER_18.md.
 */
class SetupAgreement(private val store: KeyValueStore, private val clock: () -> Long = System::currentTimeMillis) {
    enum class State {
        /** Never asked: a new installation, or one from before the question. The cloud goes on, and nothing names the device to the service. */
        UNANSWERED,
        ADULT,
        /** Someone under 18, and no parent or guardian has agreed yet. Setup doesn't go on from here. */
        NEEDS_PARENT,
        UNDER_18,
        /** The parent or guardian took it back. The cloud stays off until the question is answered again. */
        WITHDRAWN,
    }

    val state: State get() = when (store.getString(WHO, null)) {
        ADULT -> State.ADULT
        CHILD -> if (store.getLong(PARENT_AT, 0L) != 0L) State.UNDER_18 else State.NEEDS_PARENT
        GONE -> State.WITHDRAWN
        else -> State.UNANSWERED
    }

    /** Setup, or the question after an update, still has to be gone through. */
    val open: Boolean get() = state.let { it != State.ADULT && it != State.UNDER_18 }

    /** Only an adult's cloud checks in, says anything about the device, or has a push token. */
    val mayCheckIn: Boolean get() = state == State.ADULT

    /** An installation from before the question keeps its cloud on while it waits for the answer. */
    val mayRunCloud: Boolean get() = !store.getBoolean(OFF, false)

    fun answerAdult() = keep { putString(WHO, ADULT).putLong(AT, clock()).putString(TERMS, TERMS_VERSION).remove(PARENT_AT).remove(OFF) }

    /** [recordMayExist]: the service may hold something about this device from before. It has to go. */
    fun answerUnder18(recordMayExist: Boolean) = keep {
        putString(WHO, CHILD).putLong(AT, clock()).remove(TERMS).remove(PARENT_AT)
        if (recordMayExist) putBoolean(DELETE, true)
    }

    /** The parent or guardian says that they are one and 18 or older, agrees to the Terms and allows the use. Their word only, see above. */
    fun parentAgrees() {
        check(state == State.NEEDS_PARENT || state == State.UNDER_18) { "Nobody asked a parent" }
        keep { putLong(PARENT_AT, clock()).putString(TERMS, TERMS_VERSION).remove(OFF) }
    }

    fun withdraw(recordMayExist: Boolean) = keep {
        putString(WHO, GONE).putBoolean(OFF, true).putLong(AT, clock()).remove(TERMS).remove(PARENT_AT)
        if (recordMayExist) putBoolean(DELETE, true)
    }

    /** What the service holds about this device still has to be deleted. Tried until the service says that it is gone. */
    val deletePending: Boolean get() = store.getBoolean(DELETE, false)
    fun recordDeleted() = keep { remove(DELETE) }

    /** For the tests and for a person who asks: what is kept, and when it was said. */
    val answeredAt: Long get() = store.getLong(AT, 0L)
    val parentAgreedAt: Long get() = store.getLong(PARENT_AT, 0L)
    val termsVersion: String? get() = store.getString(TERMS, null)

    /** An answer that couldn't be written is no answer: the caller says so, and the person can report it. */
    private fun keep(change: KeyValueStore.Editor.() -> Unit) {
        if (!store.edit().apply(change).commit()) throw IOException("commit")
    }

    companion object {
        /** The day on https://enablit.pages.dev/terms/ ("Last updated"). Change it together with that page. */
        const val TERMS_VERSION = "2026-12-28"

        private const val WHO = "agreement_who"
        private const val AT = "agreement_at"
        private const val PARENT_AT = "agreement_parent_at"
        private const val TERMS = "agreement_terms"
        private const val DELETE = "agreement_delete_record"
        /** From a withdrawal until somebody has agreed again: "someone under 18" alone doesn't turn the cloud on. */
        private const val OFF = "agreement_cloud_off"
        private const val ADULT = "adult"
        private const val CHILD = "under18"
        private const val GONE = "withdrawn"
    }
}
