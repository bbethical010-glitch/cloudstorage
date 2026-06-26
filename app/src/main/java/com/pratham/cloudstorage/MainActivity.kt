package com.pratham.cloudstorage

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.pratham.cloudstorage.ui.navigation.AppNavigation
import com.pratham.cloudstorage.RelayTunnelClient

class MainActivity : ComponentActivity() {

    private lateinit var relayTunnelClient: RelayTunnelClient
    private var isWebAppReady = false
    private var selectedUri: String? = null
    private var shareCode: String = ""
    private var relayBaseUrl: String = ""
    private var isNodeRunning = false
    private var tunnelStatus: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize Relay Tunnel Client
        initializeRelayTunnelClient()

        setContent {
            // We use a Surface to set the background color
            Surface(color = Color.White) {
                AppNavigation()
            }
        }
    }

    private fun initializeRelayTunnelClient() {
        // Load configuration from SharedPreferences or use defaults
        val prefs: SharedPreferences = getSharedPreferences("app_config", Context.MODE_PRIVATE)
        shareCode = prefs.getString("share_code", "") ?: ""
        relayBaseUrl = prefs.getString("relay_base_url", "") ?: ""

        // If not configured, show setup UI (for now, use defaults for demo)
        if (shareCode.isEmpty() || relayBaseUrl.isEmpty()) {
            // In a real app, we would navigate to setup screen
            // For now, use placeholder values
            shareCode = "DEFAULT_SHARE_CODE"
            relayBaseUrl = "https://your-relay-url.onrender.com"

            // Save for next time
            prefs.edit()
                .putString("share_code", shareCode)
                .putString("relay_base_url", relayBaseUrl)
                .apply()
        }

        // Initialize the tunnel client
        relayTunnelClient = RelayTunnelClient(
            context = this,
            relayBaseUrl = relayBaseUrl,
            shareCode = shareCode,
            rootUri = Uri.parse("content://") // Placeholder - in real app, this would be the SAF root uri
        ) { status ->
            tunnelStatus = status.name
            Log.d("MainActivity", "Tunnel status changed to: $tunnelStatus")
            // Update UI if needed
        }

        // Start the tunnel client
        relayTunnelClient.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Stop the relay tunnel client when activity is destroyed
        relayTunnelClient.stop()
    }
}