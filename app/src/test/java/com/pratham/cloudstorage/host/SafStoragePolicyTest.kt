package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import com.pratham.cloudstorage.BinStorage
import com.pratham.cloudstorage.HostStorage
import com.pratham.cloudstorage.OfflineStorage
import com.pratham.cloudstorage.SafBinStorage
import com.pratham.cloudstorage.SafHostStorage
import com.pratham.cloudstorage.SafOfflineStorage
import com.pratham.cloudstorage.StoragePolicyContract
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The rules every host's storage keeps, on the phone's SAF storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SafStoragePolicyTest : StoragePolicyContract() {
    @get:Rule val temporary = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val tree = DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "primary:")
    override val folder: File get() = FakeDriveProvider.root
    override val host: HostStorage get() = SafHostStorage(context, tree)
    override val files: OfflineStorage get() = SafOfflineStorage(context, tree)
    override val binStorage: BinStorage get() = SafBinStorage(context, tree)

    @Before fun plugIn() {
        FakeDriveProvider.root = temporary.newFolder("drive").canonicalFile
        FakeDriveProvider.order = { it }
        Robolectric.buildContentProvider(FakeDriveGateway::class.java).create(ProviderInfo().apply {
            authority = FakeDriveProvider.AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
        context.contentResolver.takePersistableUriPermission(tree, 3)
        context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putString("selected_uri", tree.toString()).commit()
    }
}
