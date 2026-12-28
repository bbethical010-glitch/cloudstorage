package com.pratham.cloudstorage

import com.pratham.cloudstorage.SetupAgreement.State
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who a cloud is for: what may happen after each answer. */
class SetupAgreementTest {
    private val store = MemoryStore()
    private var now = 1_000L
    private val agreement get() = SetupAgreement(store) { now }

    private fun says(state: State, checksIn: Boolean, runs: Boolean, open: Boolean) = with(agreement) {
        assertEquals(state, this.state); assertEquals(checksIn, mayCheckIn); assertEquals(runs, mayRunCloud); assertEquals(open, this.open)
    }

    @Test fun beforeTheAnswerTheCloudRunsAndNothingIsSent() = says(State.UNANSWERED, checksIn = false, runs = true, open = true)

    @Test fun anAdultsCloudChecksIn() {
        agreement.answerAdult()
        says(State.ADULT, checksIn = true, runs = true, open = false)
        assertEquals(1_000L, agreement.answeredAt)
        assertEquals(SetupAgreement.TERMS_VERSION, agreement.termsVersion)
        assertFalse(agreement.deletePending)
    }

    @Test fun someoneUnder18NeedsAParentAndNeverChecksIn() {
        agreement.answerUnder18(recordMayExist = false)
        says(State.NEEDS_PARENT, checksIn = false, runs = true, open = true)
        assertNull("they don't agree to the Terms themselves", agreement.termsVersion)
        now = 2_000L; agreement.parentAgrees()
        says(State.UNDER_18, checksIn = false, runs = true, open = false)
        assertEquals(1_000L, agreement.answeredAt); assertEquals(2_000L, agreement.parentAgreedAt)
        assertEquals(SetupAgreement.TERMS_VERSION, agreement.termsVersion)
    }

    @Test fun aParentCannotAgreeToWhatNobodyAsked() {
        assertThrows(IllegalStateException::class.java) { agreement.parentAgrees() }
        agreement.answerAdult()
        assertThrows(IllegalStateException::class.java) { agreement.parentAgrees() }
    }

    @Test fun afterAWithdrawalTheCloudStaysOffUntilSomebodyAgreedAgain() {
        agreement.answerUnder18(false); agreement.parentAgrees(); agreement.withdraw(recordMayExist = false)
        says(State.WITHDRAWN, checksIn = false, runs = false, open = true)
        assertNull(agreement.termsVersion); assertEquals(0L, agreement.parentAgreedAt)
        agreement.answerUnder18(false)
        says(State.NEEDS_PARENT, checksIn = false, runs = false, open = true)
        agreement.parentAgrees()
        says(State.UNDER_18, checksIn = false, runs = true, open = false)
        agreement.withdraw(false); agreement.answerAdult()
        says(State.ADULT, checksIn = true, runs = true, open = false)
    }

    @Test fun aRecordThatHasToGoIsRememberedUntilItIsGone() {
        agreement.answerUnder18(recordMayExist = true); assertTrue(agreement.deletePending)
        agreement.parentAgrees(); assertTrue(agreement.deletePending)
        agreement.recordDeleted(); assertFalse(agreement.deletePending)
        agreement.withdraw(recordMayExist = false); assertFalse(agreement.deletePending)
    }

    @Test fun anAnswerThatCannotBeWrittenIsSaid() {
        store.failCommit = true
        assertThrows(IOException::class.java) { agreement.answerAdult() }
    }
}
