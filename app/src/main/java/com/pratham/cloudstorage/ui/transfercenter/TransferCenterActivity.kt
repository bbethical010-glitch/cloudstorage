package com.pratham.cloudstorage.ui.transfercenter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.pratham.cloudstorage.ui.theme.CloudStorageTheme

/**
 * Transfer Center Activity - Hosts the TransferCenterScreen composable
 */
class TransferCenterActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CloudStorageTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.White
                ) {
                    TransferCenterScreen()
                }
            }
        }
    }
}