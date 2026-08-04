package com.pratham.cloudstorage.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.pratham.cloudstorage.TransferManager
import kotlinx.coroutines.flow.map

class TransferViewModel(application: Application) : AndroidViewModel(application) {
    val activeTransfers = TransferManager.transferItems.map { it.values.toList() }
    val transferHistory = TransferManager.transferHistory
}
