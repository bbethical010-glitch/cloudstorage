package com.pratham.cloudstorage

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.webkit.WebViewAssetLoader

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private var isWebAppReady = false
    private var selectedUri: String? = null
    private var shareCode: String = ""
    private var relayBaseUrl: String = ""
    private var isNodeRunning = false
    private var tunnelStatus: String = ""
    private var showPasswordSetup = false
    private var showShareRoleSheet = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Surface(color = Color.White) {
                // Empty content for now - we are developing the design system
            }
        }
        setupWebView()
    }

    private fun setupWebView() {
        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient() // Fixed: was WebViewClient
        // Load the web app from assets
        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun updateWebState() {
        if (::webView.isInitialized && isWebAppReady) {
            webView.evaluateJavascript(
                "window.updateNativeState(" +
                        "{selectedUri: '${selectedUri ?: ""}', " +
                        "shareCode: '$shareCode', " +
                        "relayBaseUrl: '$relayBaseUrl', " +
                        "isNodeRunning: $isNodeRunning, " +
                        "tunnelStatus: '$tunnelStatus', " +
                        "showPasswordSetup: $showPasswordSetup, " +
                        "showShareRoleSheet: $showShareRoleSheet" +
                "})", null
            )
        }
    }
}