<#
  Easy Storage Cloud: relay upload reset checks (check 2 = Render, check 4 = local relay).
  Windows PowerShell 5.1+ helper. Run from this folder:

    powershell -ExecutionPolicy Bypass -File .\phone-check.ps1 <command> [label]

  Commands:
    preflight              Check adb, Java 17, exactly one phone, print model/Android version.
    install                Install app-debug.apk (adb install -r).
    makefiles              Create the 1 MiB, 3 MiB and 7 MiB synthetic test files in work\files.
    status                 Show the app's latest tunnel events (connected / reset).
    start-capture <label>  Clear logcat and start recording it to work\raw\<label>.log.
    stop-capture <label>   Stop recording, write work\results\<label>.filtered.log and .summary.txt.
    start-relay            Start the bundled local relay on port 8787 (needs Java 17).
    reverse                adb reverse tcp:8787 tcp:8787 (phone 127.0.0.1:8787 -> this laptop).
    unreverse              Remove that port reverse.
    stop-relay             Stop the local relay.
    summary                Print every summary in work\results.
    cleanup                Remove raw logs, the port reverse and the relay. Keeps work\results.

  Nothing here sends data off this laptop. Raw logcat stays in work\raw and is deleted by cleanup.
#>
param(
    [Parameter(Position = 0)][string]$Command = "help",
    [Parameter(Position = 1)][string]$Label = ""
)

# "Continue": Windows PowerShell 5.1 turns any adb stderr output into a terminating error under "Stop".
# Failures this script cares about are raised explicitly with throw.
$ErrorActionPreference = "Continue"
$Kit = $PSScriptRoot
$Work = Join-Path $Kit "work"
$Raw = Join-Path $Work "raw"
$Results = Join-Path $Work "results"
$Files = Join-Path $Work "files"
$Package = "com.pratham.cloudstorage"
$RelayPort = 8787
$ExpectedConsole = "index-D4jruRtx.js"   # same web console build Render serves
$AppTags = @("RelayDebug", "RelayTunnelClient", "StreamingUploadProxy")
foreach ($d in @($Work, $Raw, $Results, $Files)) { New-Item -ItemType Directory -Force -Path $d | Out-Null }

function Need-Label {
    if (-not $Label -or $Label -notmatch '^[A-Za-z0-9_-]+$') { throw "Give a label made of letters, digits, - or _ (for example render-3mib)." }
}

function Adb { & adb @args }

function Get-AppPids {
    $out = (& adb shell pidof $Package 2>$null)
    if ($out) { return ($out.Trim() -split '\s+') } else { return @() }
}

function Redact([string]$line) {
    $line = $line -replace '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}', '<uuid>'
    $line = $line -replace '\b[0-9a-fA-F]{16,}\b', '<hex>'
    $line = $line -replace '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}', '<email>'
    $line = $line -replace '(?i)bearer\s+\S+', 'Bearer <redacted>'
    $line = $line -replace '(?i)(https?|wss?)://\S+', '<url>'
    $line = $line -replace '(content|file)://\S+', '<path>'
    $line = $line -replace '/(storage|sdcard|data)/\S+', '<path>'
    $line = $line -replace '\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b', '<ip>'
    return $line
}

# threadtime: "MM-DD HH:MM:SS.mmm  PID  TID L Tag: message"
$LineRx = '^(\d\d-\d\d \d\d:\d\d:\d\d\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEF])\s+(.*?)\s*:\s(.*)$'

function Parse-Time([string]$t) {
    return [datetime]::ParseExact("2000-" + $t, "yyyy-MM-dd HH:mm:ss.fff", [Globalization.CultureInfo]::InvariantCulture)
}

function Filter-And-Summarize([string]$label) {
    $rawFile = Join-Path $Raw "$label.log"
    if (-not (Test-Path $rawFile)) { throw "No raw capture for $label." }
    $pidFile = Join-Path $Raw "$label.pids"
    $pids = @{}
    if (Test-Path $pidFile) { Get-Content $pidFile | ForEach-Object { if ($_) { $pids[$_.Trim()] = $true } } }
    $lines = Get-Content $rawFile -Encoding UTF8
    foreach ($l in $lines) {
        if ($l -match "Start proc (\d+):$([regex]::Escape($Package))") { $pids[$Matches[1]] = $true }
    }
    $kept = New-Object System.Collections.Generic.List[string]
    foreach ($l in $lines) {
        if ($l -notmatch $LineRx) { continue }
        $procId = $Matches[2]; $tag = $Matches[5]; $msg = $Matches[6]
        $keep = $pids.ContainsKey($procId) -or ($AppTags -contains $tag) -or
            (($l -match [regex]::Escape($Package)) -and ($tag -match 'ActivityManager|lowmemorykiller|lmkd|AndroidRuntime|libprocessgroup'))
        if ($keep) { $kept.Add((Redact $l)) }
    }
    $filtered = Join-Path $Results "$label.filtered.log"
    $kept | Set-Content -Path $filtered -Encoding UTF8

    $text = $kept -join "`n"
    $resets = @($kept | Where-Object { $_ -match 'RELAY_TRANSPORT_RESET' })
    $connErrors = @($kept | Where-Object { $_ -match 'ERROR RELAY_CONNECTION cause' })
    $closes = @($kept | Where-Object { $_ -match 'WEBSOCKET_CLOSE code=' })
    $oom = @($kept | Where-Object { $_ -match 'OutOfMemoryError|FATAL EXCEPTION|lowmemorykiller|lmkd.*kill|Low on memory' })
    $timeouts = @($kept | Where-Object { $_ -match 'SocketTimeoutException|RELAY_SOCKET_TIMEOUT|writePingFrame' })
    $resetsRead = @($connErrors | Where-Object { $_ -match 'WebSocketReader|SocketInputStream|readHeader|okio\..*read' })
    $resetsWrite = @($connErrors | Where-Object { $_ -match 'WebSocketWriter|SocketOutputStream|writeOneFrame' })
    $connected = @($kept | Where-Object { $_ -match 'AGENT_CONNECTED' })

    # GC pauses (ART): "... paused 1.234ms total 56.789ms"
    $maxPauseMs = 0.0; $maxTotalMs = 0.0; $blockingGc = 0
    foreach ($l in $kept) {
        if ($l -match 'Waiting for a blocking GC') { $blockingGc++ }
        if ($l -match 'GC freed') {
            foreach ($m in [regex]::Matches($l, '(paused|total) ([0-9.]+)(us|ms|s)\b')) {
                $v = [double]::Parse($m.Groups[2].Value, [Globalization.CultureInfo]::InvariantCulture)
                switch ($m.Groups[3].Value) { "us" { $v = $v / 1000 } "s" { $v = $v * 1000 } }
                if ($m.Groups[1].Value -eq "paused" -and $v -gt $maxPauseMs) { $maxPauseMs = $v }
                if ($m.Groups[1].Value -eq "total" -and $v -gt $maxTotalMs) { $maxTotalMs = $v }
            }
        }
    }

    # Heartbeat gaps and app-log silence before the first reset.
    $maxHbGap = 0.0; $prevHb = $null; $silenceBeforeReset = $null; $prevApp = $null; $maxAppSilence = 0.0
    foreach ($l in $kept) {
        if ($l -notmatch $LineRx) { continue }
        $t = Parse-Time $Matches[1]
        $linePid = $Matches[2]
        if ($l -match 'HEARTBEAT_SENT') {
            if ($prevHb) { $g = ($t - $prevHb).TotalSeconds; if ($g -gt $maxHbGap) { $maxHbGap = $g } }
            $prevHb = $t
        }
        if ($pids.ContainsKey($linePid)) {
            if ($prevApp) { $g = ($t - $prevApp).TotalSeconds; if ($g -gt $maxAppSilence) { $maxAppSilence = $g } }
            if ($l -match 'RELAY_TRANSPORT_RESET' -and $null -eq $silenceBeforeReset -and $prevApp) { $silenceBeforeReset = ($t - $prevApp).TotalSeconds }
            $prevApp = $t
        }
    }

    $hint = "no tunnel drop seen"
    if ($resets.Count -gt 0) {
        if ($oom.Count -gt 0) { $hint = "C (device memory / process kill) - check OOM lines" }
        elseif ($timeouts.Count -gt 0) { $hint = "A (app stopped reading: ping/read timeout)" }
        elseif ($resetsRead.Count -gt 0) { $hint = "B likely (connection reset/EOF while reading: proxy or network)" }
        elseif ($resetsWrite.Count -gt 0) { $hint = "peer closed the socket (Broken pipe on write): A or B, decide by comparing Render vs local relay" }
        else { $hint = "tunnel dropped; cause frames not recognised - read ERROR RELAY_CONNECTION lines" }
        if ($maxPauseMs -ge 500) { $hint += "; long GC pause seen (C possible)" }
    }

    $summary = @(
        "label: $label",
        "captured_lines_kept: $($kept.Count)",
        "agent_connected_events: $($connected.Count)",
        "relay_transport_resets: $($resets.Count)",
        "websocket_close: " + (($closes | ForEach-Object { if ($_ -match 'code=(\S+)') { $Matches[1] } }) -join ","),
        "timeout_markers: $($timeouts.Count)",
        "oom_or_kill_markers: $($oom.Count)",
        "gc_max_pause_ms: $([math]::Round($maxPauseMs,1))  gc_max_total_ms: $([math]::Round($maxTotalMs,1))  blocking_gc_waits: $blockingGc",
        "max_heartbeat_gap_s: $([math]::Round($maxHbGap,1))  (normal ~5)",
        "max_app_log_silence_s: $([math]::Round($maxAppSilence,1))",
        "app_log_silence_before_first_reset_s: $(if ($null -ne $silenceBeforeReset) { [math]::Round($silenceBeforeReset,1) } else { 'n/a' })",
        "suggested_class: $hint",
        "first_reset_lines:"
    ) + ($resets | Select-Object -First 3) + @("connection_error_frames:") + ($connErrors | Select-Object -First 6)
    $summaryFile = Join-Path $Results "$label.summary.txt"
    $summary | Set-Content -Path $summaryFile -Encoding UTF8
    $summary | ForEach-Object { Write-Output $_ }
}

switch ($Command) {
    "preflight" {
        $adb = Get-Command adb -ErrorAction SilentlyContinue
        if (-not $adb) { throw "adb not found. Install Android SDK Platform-Tools and add its folder to PATH." }
        Write-Output ("adb: " + (& adb version | Select-Object -First 1))
        $java = Get-Command java -ErrorAction SilentlyContinue
        if ($java) {
            $v = (& cmd /c "java -version 2>&1" | Select-Object -First 1)
            Write-Output "java: $v"
            if ($v -notmatch '"(1[7-9]|[2-9]\d)[".]') { Write-Output "WARNING: Java 17 or newer is needed for check 4 (local relay)." }
        } else { Write-Output "WARNING: java not found. Check 4 needs Java 17 (for example Eclipse Temurin 17)." }
        $devices = @(& adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' })
        $unauth = @(& adb devices | Where-Object { $_ -match 'unauthorized' })
        if ($unauth.Count -gt 0) { throw "Phone is 'unauthorized': unlock it and accept the USB debugging prompt, then rerun." }
        if ($devices.Count -ne 1) { throw "Expected exactly one phone, found $($devices.Count). Connect one phone with USB debugging on." }
        Write-Output ("model: " + (& adb shell getprop ro.product.model).Trim())
        Write-Output ("android: " + (& adb shell getprop ro.build.version.release).Trim() + " (sdk " + (& adb shell getprop ro.build.version.sdk).Trim() + ")")
        $installed = (& adb shell pm list packages $Package) -match [regex]::Escape($Package)
        Write-Output ("app_installed: " + [bool]$installed)
        Write-Output "preflight: OK"
    }
    "install" {
        $apk = Join-Path $Kit "app-debug.apk"
        $out = (& adb install -r $apk 2>&1) -join "`n"
        Write-Output $out
        if ($out -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match') {
            throw "A differently signed copy of the app is installed. Ask the phone owner before uninstalling it (uninstall deletes that app's data): adb uninstall $Package"
        }
        if ($out -notmatch 'Success') { throw "Install did not succeed." }
    }
    "makefiles" {
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        $specs = @(@{ Name = "check-1mib.bin"; Size = 1048576 }, @{ Name = "check-3mib.bin"; Size = 3145745 }, @{ Name = "check-7mib.bin"; Size = 7340049 })
        foreach ($s in $specs) {
            $bytes = New-Object byte[] $s.Size
            $rng.GetBytes($bytes)
            $path = Join-Path $Files $s.Name
            [System.IO.File]::WriteAllBytes($path, $bytes)
            $hash = (Get-FileHash -Algorithm SHA256 $path).Hash.ToLower()
            Write-Output "$($s.Name)  $($s.Size) bytes  sha256=$hash"
        }
        Write-Output "files folder: $Files"
    }
    "status" {
        $lines = & adb logcat -d -v threadtime -s RelayDebug:D
        $lines | Where-Object { $_ -match 'AGENT_CONNECTED|RELAY_TRANSPORT_RESET|WEBSOCKET_SESSION_END|RELAY_BACKOFF|RELAY_UNKNOWN_HOST|RELAY_CONNECT_EXCEPTION|RELAY_SSL' } |
            Select-Object -Last 8 | ForEach-Object { Redact $_ }
    }
    "start-capture" {
        Need-Label
        $pidPath = Join-Path $Raw "$Label.capture"
        if (Test-Path $pidPath) { throw "Capture $Label already running. Stop it first." }
        & adb logcat -c
        Get-AppPids | Set-Content -Path (Join-Path $Raw "$Label.pids")
        $rawFile = Join-Path $Raw "$Label.log"
        $p = Start-Process -FilePath "adb" -ArgumentList @("logcat", "-v", "threadtime") -RedirectStandardOutput $rawFile -RedirectStandardError (Join-Path $Raw "$Label.err") -NoNewWindow -PassThru
        $p.Id | Set-Content -Path $pidPath
        Write-Output "capture $Label started at $(Get-Date -Format 'HH:mm:ss')"
    }
    "stop-capture" {
        Need-Label
        $pidPath = Join-Path $Raw "$Label.capture"
        if (-not (Test-Path $pidPath)) { throw "No running capture named $Label." }
        Get-AppPids | Add-Content -Path (Join-Path $Raw "$Label.pids")
        Stop-Process -Id ([int](Get-Content $pidPath)) -ErrorAction SilentlyContinue
        Remove-Item $pidPath
        Start-Sleep -Milliseconds 500
        Write-Output "capture $Label stopped at $(Get-Date -Format 'HH:mm:ss')"
        Filter-And-Summarize $Label
    }
    "start-relay" {
        $bat = Join-Path $Kit "relay\bin\relay.bat"
        if (-not (Test-Path $bat)) { throw "relay\bin\relay.bat not found in the kit." }
        $env:PORT = "$RelayPort"
        $env:RELAY_DATA_DIR = (Join-Path $Work "relay-data")
        $env:RELAY_MAX_BUFFERED_REQUEST_BYTES = "1048576"   # same as render.yaml
        Start-Process -FilePath $bat -RedirectStandardOutput (Join-Path $Work "relay.out.log") -RedirectStandardError (Join-Path $Work "relay.err.log") -NoNewWindow | Out-Null
        $ok = $false
        for ($i = 0; $i -lt 60; $i++) {
            Start-Sleep -Seconds 1
            try {
                $page = Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 "http://127.0.0.1:$RelayPort/"
                $ok = $true; break
            } catch { }
        }
        if (-not $ok) { throw "Local relay did not answer on port $RelayPort. See work\relay.err.log." }
        if ($page.Content -notmatch [regex]::Escape($ExpectedConsole)) { Write-Output "WARNING: local console build differs from Render's ($ExpectedConsole)." }
        Write-Output "local relay running on http://127.0.0.1:$RelayPort (console $ExpectedConsole)"
        Write-Output "If Windows Firewall asks about Java, Cancel is fine: only this laptop and the USB-connected phone use it."
    }
    "reverse" { & adb reverse "tcp:$RelayPort" "tcp:$RelayPort"; & adb reverse --list }
    "unreverse" { & adb reverse --remove "tcp:$RelayPort" 2>$null; & adb reverse --list }
    "stop-relay" {
        $procs = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*RelayServerKt*' }
        foreach ($p in $procs) { Stop-Process -Id $p.ProcessId -Force }
        Write-Output "stopped $(@($procs).Count) relay process(es)"
    }
    "summary" {
        Get-ChildItem $Results -Filter *.summary.txt | Sort-Object LastWriteTime | ForEach-Object {
            Write-Output "===== $($_.Name)"; Get-Content $_.FullName | Select-Object -First 13
        }
    }
    "cleanup" {
        & adb reverse --remove "tcp:$RelayPort" 2>$null
        $procs = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*RelayServerKt*' }
        foreach ($p in $procs) { Stop-Process -Id $p.ProcessId -Force }
        Remove-Item -Recurse -Force $Raw, (Join-Path $Work "relay-data") -ErrorAction SilentlyContinue
        Write-Output "raw logs and relay data removed; results kept in $Results"
    }
    default { Write-Output "Commands: preflight install makefiles status start-capture stop-capture start-relay reverse unreverse stop-relay summary cleanup" }
}
