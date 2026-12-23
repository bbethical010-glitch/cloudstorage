package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.StoragePolicyContract
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** The rules every host's storage keeps, on a computer's drive. */
class DriveStoragePolicyTest : StoragePolicyContract() {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var drive: TestDrive
    override val folder get() = drive.mount
    override val host get() = drive.storage
    override val files get() = drive.storage
    override val binStorage get() = drive.storage

    @Before fun plugIn() { drive = TestDrive(temporary.root); drive.check() }
    @After fun stop() = drive.scope.cancel()
}
