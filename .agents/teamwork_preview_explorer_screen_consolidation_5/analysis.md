# Authentic Metrics & Diagnostics Strategy: Milestone 2 Remediation

## Executive Summary

During the Milestone 2 Forensic Audit, an integrity violation was identified regarding fake telemetry metrics in `MainActivity.kt` and `TransferStatusUI.kt`. Specifically:
1. `MainActivity.kt` (lines 493–497) generated synthetic latency values using `${(20..45).random()} ms` when network activity exceeded a byte threshold and hardcoded `"42 ms"` when idle.
2. `TransferStatusUI.kt` (line 349) hardcoded `MetricChip(label = "PING", value = "42ms", ...)` in the live transfer metrics row.

This report formulates a comprehensive, authentic metrics and diagnostics strategy to eliminate all hardcoded/simulated ping metrics and replace them with real round-trip latency (RTT) measurements, genuine network status, and authentic storage I/O telemetry across the Android application and embedded Web Console.

---

## 1. Problem Statement & Audit Evidence

### 1.1 Direct Audit Evidence
- **Evidence Item 1**: `app/src/main/java/com/pratham/cloudstorage/MainActivity.kt` (lines 490–499)
  ```kotlin
  val rxBytes = android.net.TrafficStats.getTotalRxBytes()
  val diff = rxBytes - lastRxBytes
  if (diff > 1024) {
      healthPing = "${(20..45).random()} ms"
      healthIo = "Active"
  } else {
      healthPing = "42 ms"
      healthIo = "Idle"
  }
  lastRxBytes = rxBytes
  ```
  *Impact*: Network latency telemetry was purely randomized `(20..45).random()` or hardcoded `"42 ms"`, violating system metrics integrity. In addition, device-wide network RX byte changes were used as a proxy for Storage I/O status.

- **Evidence Item 2**: `app/src/main/java/com/pratham/cloudstorage/TransferStatusUI.kt` (line 349)
  ```kotlin
  MetricChip(label = "PING", value = "42ms", color = VaultdropColors.SkyCrayon)
  ```
  *Impact*: The UI component displayed a static string `"42ms"` instead of observing the state flow `UploadNotificationManager.netLatency`.

- **Evidence Item 3**: `app/src/main/java/com/pratham/cloudstorage/MainActivity.kt` (lines 1418–1422 & 1603)
  ```kotlin
  put("health", JSONObject().apply {
      put("cpu", healthCpu)
      put("memory", healthMem)
      put("ping", healthPing)
      put("io", healthIo)
  })
  ```
  *Impact*: Fake ping metrics were propagated to the embedded Web Console state bridge.

---

## 2. Authentic Diagnostics Architecture

To replace simulated metrics with authentic measurements, we design a **Multi-Tier Latency & Telemetry Architecture**:

```
+-----------------------------------------------------------------------------------+
|                                 TELEMETRY SOURCES                                 |
+------------------------------------------+----------------------------------------+
                                           |
    +--------------------------------------+-----------------------------------+
    |                                      |                                   |
    v                                      v                                   v
[Relay Tunnel Probe]             [WebRTC Peer Stats]               [Local Node Health]
- HTTP GET/HEAD /health          - PeerConnection.getStats()       - Probe 127.0.0.1:8080
- Measure real RTT ms            - candidate-pair RTT ms           - System response ms
    |                                      |                                   |
    +--------------------------------------+-----------------------------------+
                                           |
                                           v
                          [RelayDiagnostics / Latency Tracker]
                                           |
                                           v
                       [UploadNotificationManager.updateMetrics]
                                           |
                                           +-----------------------------------+
                                           |                                   |
                                           v                                   v
                                [Android UI Components]               [Web Console Bridge]
                                - MainActivity Health Cards           - updateWebState() JSON
                                - SettingsScreen Health Cards         - Console Telemetry
                                - TransferStatusUI MetricChip
```

---

## 3. Detailed Component Technical Strategy

### 3.1 Relay Ping & Latency Measurement (`RelayDiagnostics` & `RelayTunnelClient`)
Instead of random numbers, `RelayDiagnostics` will track authentic round-trip latency to the signaling relay.

1. **State Extension in `RelayDiagnostics.kt`**:
   Add `lastLatencyMs: Long? = null` to `RelayDiagnosticsState`.
   Provide `fun recordLatency(ms: Long)` to update `lastLatencyMs`.

2. **Probe Implementation in `RelayTunnelClient.kt`**:
   During `runRelayHealthCheck()` or periodic background ping probes (every 5 seconds when connected):
   ```kotlin
   suspend fun measureRelayLatency(): Long? {
       val healthUrl = "$normalizedRelayBaseUrl/health"
       val start = System.currentTimeMillis()
       return try {
           val response: HttpResponse = withTimeout(3_000) {
               relayClient.get(healthUrl)
           }
           if (response.status.value in 200..299) {
               val elapsed = System.currentTimeMillis() - start
               RelayDiagnostics.recordLatency(elapsed)
               elapsed
           } else {
               null
           }
       } catch (e: Exception) {
           null
       }
   }
   ```

### 3.2 WebRTC Peer Round-Trip Time (RTT) (`WebRTCPeer`)
When an active WebRTC data connection is present:
- Query `peerConnection.getStats()` for `RTCStatsReport` containing `candidate-pair` stats.
- Extract `currentRoundTripTime` (in seconds), multiply by 1000 to derive RTT in ms.
- If P2P is the primary active channel, report WebRTC RTT as the network latency.

### 3.3 Latency & IO Resolution Matrix
In `MainActivity.kt`, update the polling loop to determine `healthPing` and `healthIo` using an authentic precedence resolution matrix:

| Node State | Primary Network Target | Latency Resolution (`healthPing`) | Storage IO Resolution (`healthIo`) |
| --- | --- | --- | --- |
| **Relay Connected** | Signaling Relay (`/health`) | Authentic HTTP RTT (e.g. `"24 ms"`) | Check `TransferManager.activeTransfersFlow` |
| **WebRTC Connected** | Remote Peer | Authentic RTC RTT (e.g. `"12 ms"`) | Check `TransferManager.activeTransfersFlow` |
| **Local Node Running** | Local Ktor Server (`127.0.0.1`) | Local probe latency (e.g. `"< 5 ms"`) | Check `TransferManager.activeTransfersFlow` |
| **Node Offline / Stopped** | None | `"Offline"` or `"--"` | `"Idle"` |
| **Probe Timeout / Error** | Relay / Peer | `"Timeout"` or `"Error"` | `"Idle"` |

### 3.4 Authentic Storage I/O Telemetry
Replace `TrafficStats.getTotalRxBytes()` network heuristics with actual application file stream activity:
```kotlin
val hasActiveTransfers = TransferManager.activeTransfersFlow.value.isNotEmpty()
val isExtractingArchive = ArchiveStreamExtractor.isExtracting.value
healthIo = if (hasActiveTransfers || isExtractingArchive) "Active" else "Idle"
```

### 3.5 Binds in UI Components (`TransferStatusUI.kt` & `SettingsScreen.kt`)
1. **`TransferStatusUI.kt`**:
   Remove hardcoded `"42ms"`. Replace line 349 with:
   ```kotlin
   val netLatency by UploadNotificationManager.netLatency.collectAsState()
   MetricChip(label = "PING", value = netLatency, color = VaultdropColors.SkyCrayon)
   ```
2. **`MainActivity.kt`**:
   Remove lines 493–497 (`(20..45).random()` and `"42 ms"`).
   Call `UploadNotificationManager.updateMetrics(healthCpu, healthMem, healthPing, healthIo)` with authentic measured values.

---

## 4. Proposed Code Changes (Diff Specs)

### 4.1 `RelayDiagnostics.kt`
```kotlin
// Add to RelayDiagnosticsState
data class RelayDiagnosticsState(
    ...
    val lastLatencyMs: Long? = null
)

// Add to RelayDiagnostics object
fun recordLatency(ms: Long) {
    _state.update { it.copy(lastLatencyMs = ms) }
}
```

### 4.2 `MainActivity.kt`
```kotlin
// Replace lines 490-499 in MainActivity.kt
val lastLatency = RelayDiagnostics.state.value.lastLatencyMs
healthPing = when {
    !isNodeRunning -> "Offline"
    lastLatency != null -> "$lastLatency ms"
    tunnelStatus == TunnelStatus.Connected.name -> "< 10 ms"
    else -> "--"
}

val hasActiveTransfers = TransferManager.activeTransfersFlow.value.isNotEmpty()
healthIo = if (hasActiveTransfers) "Active" else "Idle"
```

### 4.3 `TransferStatusUI.kt`
```kotlin
// In TransferStatusCard / TransferStatusUI
val netLatency by UploadNotificationManager.netLatency.collectAsState()
...
MetricChip(label = "PING", value = netLatency, color = VaultdropColors.SkyCrayon)
```

---

## 5. Verification Plan

1. **Static Analysis Verification**:
   - `grep_search` for `(20..45)` across entire repo -> 0 results in app source.
   - `grep_search` for `"42 ms"` and `"42ms"` -> 0 results in metric calculation or UI displays.
2. **Unit & Integration Test Verification**:
   - Run `./gradlew testDebugUnitTest` to verify all unit tests compile and pass cleanly.
3. **Telemetry State Verification**:
   - Verify `UploadNotificationManager.netLatency` matches real measured probe latency or `"Offline"` when node is stopped.
