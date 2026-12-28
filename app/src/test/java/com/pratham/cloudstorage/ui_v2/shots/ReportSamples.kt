package com.pratham.cloudstorage.ui_v2.shots

import com.pratham.cloudstorage.MadeReport

internal object ReportSamples {
    const val NOW = 1_798_000_000_000
    private const val DAY = 86_400_000L
    val all = listOf(
        MadeReport("8f3a21c0" + "0".repeat(24), "Couldn't upload it", NOW - 60_000, "The upload stopped at 40% and I had to start again.", MadeReport.State.WAITING),
        MadeReport("1b77de90" + "0".repeat(24), "Couldn't delete it", NOW - DAY, null, MadeReport.State.SENT),
        MadeReport("c04e55aa" + "0".repeat(24), "Written by hand", NOW - 20 * DAY, "My pen drive wasn't found after a restart.", MadeReport.State.SENT))
}
