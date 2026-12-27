# Finds, stops and checks the trading app's own JVM (B-114). Called by start-app.bat and
# stop-app.bat, so the rule for "which process is the app" is written once and the two scripts
# cannot drift apart.
#
# Why not just "whatever listens on 8080": a JVM that is alive but not listening (still booting,
# hung, or failed to bind) survived both scripts, and the next start then failed without a trace.
#
# How the app is recognised: `mvn spring-boot:run` (Spring Boot 3.4) always FORKS a child JVM whose
# command line is `java ... -cp <classpath> com.example.trading.IntradayApplication`, so the main
# class is on the child's command line (checked in the plugin's AbstractRunMojo.run: agents, JVM
# args, classpath, then the main class). The parent Maven JVM and its cmd wrapper carry
# `spring-boot:run` instead and never the main class; -Action Stop stops those too, because they
# outlive the app they started and hold target\ open (how a later `mvn clean` failed).
#
# Every action writes plain lines to stdout; the caller redirects them into its own log.
#
#   -Action Stop        stop the app JVM(s) and any leftover Maven launcher, naming each one
#   -Action WaitListen  after a launch, wait up to -WaitSeconds for something to listen on -Port
#                       and say which PID it is, or print an ERROR line

param(
    [ValidateSet('Stop', 'WaitListen')]
    [string]$Action = 'Stop',
    [int]$Port = 8080,
    [int]$WaitSeconds = 300
)

$MainClass = 'com.example.trading.IntradayApplication'

function Stamp([string]$text) {
    Write-Output ("{0:yyyy-MM-dd HH:mm:ss} {1}" -f (Get-Date), $text)
}

function Get-AppJvms {
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -and $_.CommandLine.Contains($MainClass) }
}

function Get-Launchers {
    Get-CimInstance Win32_Process -Filter "Name='cmd.exe' OR Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -and $_.CommandLine -like '*spring-boot:run*' }
}

function Stop-One($proc, [string]$what) {
    $started = if ($proc.CreationDate) { '{0:yyyy-MM-dd HH:mm:ss}' -f $proc.CreationDate } else { 'unknown' }
    try {
        Stop-Process -Id $proc.ProcessId -Force -ErrorAction Stop
        Stamp ("Stopped $what PID " + $proc.ProcessId + " (started $started).")
    } catch {
        Stamp ("[WARN] Could not stop $what PID " + $proc.ProcessId + " (started $started): " + $_.Exception.Message)
    }
}

if ($Action -eq 'Stop') {
    $apps = @(Get-AppJvms)
    if ($apps.Count -eq 0) { Stamp "No app JVM ($MainClass) is running." }
    foreach ($p in $apps) { Stop-One $p 'app JVM' }
    foreach ($p in @(Get-Launchers)) { Stop-One $p 'leftover Maven launcher' }
    exit 0
}

# WaitListen
$begun = Get-Date
$deadline = (Get-Date).AddSeconds($WaitSeconds)
while ((Get-Date) -lt $deadline) {
    $listener = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($listener) {
        $owner = $listener.OwningProcess
        $isApp = @(Get-AppJvms | Where-Object { $_.ProcessId -eq $owner }).Count -gt 0
        if ($isApp) {
            Stamp ("App is up: listening on " + $listener.LocalAddress + ":$Port as PID $owner.")
            exit 0
        }
        Stamp ("[ERROR] Port $Port is held by PID $owner, which is not the app JVM. The app cannot bind.")
        exit 1
    }
    # Give the launcher 20 s to appear before reading its absence as a failed start.
    if (((Get-Date) - $begun).TotalSeconds -ge 20 -and
            @(Get-AppJvms).Count -eq 0 -and @(Get-Launchers).Count -eq 0) {
        Stamp "[ERROR] The app JVM is not running and nothing listens on port $Port. See logs\trading-app.log."
        exit 1
    }
    Start-Sleep -Seconds 5
}
Stamp "[ERROR] Nothing listened on port $Port within $WaitSeconds s of the launch. See logs\trading-app.log."
exit 1
