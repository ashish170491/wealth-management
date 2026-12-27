@echo off
setlocal
set "LOG=%~dp0logs\start-app.log"
if not exist "%~dp0logs" mkdir "%~dp0logs"

REM The build and port-kill phases are logged so a failed scheduled run leaves a trace -
REM before this the whole script wrote to a console Task Scheduler discards, and two
REM consecutive 09:00 failures produced no evidence at all (B-114).
REM
REM Each phase closes its own redirect. Do NOT wrap the whole script in one: `start` below
REM hands its inherited handles to a cmd child that lives as long as the app, which keeps
REM the log file open and makes the NEXT run die silently at the redirect - the same
REM invisible failure this logging exists to prevent (found 2026-09-16, B-114).
REM A leaked handle on the log (an older build of this script let the app JVM inherit one)
REM must never stop the app from starting. Probe first and fall back rather than dying at
REM the redirect, which produces exactly the silent failure this logging exists to prevent.
>>"%LOG%" echo. 2>nul || set "LOG=%~dp0logs\start-app-alt-%RANDOM%.log"

REM Keep the machine awake through the build and while the app runs (B-173). The 09:00 task
REM wakes this laptop, but Modern Standby let it fall asleep mid-build on 13 Oct 2026 and the
REM app came up at 11:43. Launched FIRST because the build is where it slept. Same handle rule as
REM Step 3: its own redirect to nul, so it never inherits ours. It exits by itself once nothing
REM has listened on 8080 for 20 minutes, and a second copy exits at once.
start "Intraday keep-awake" /B powershell -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File "%~dp0scripts\keep-awake.ps1" > nul 2>&1
>> "%LOG%" echo [Step 0] Keep-awake helper launched at %TIME% (B-173).

REM The old app is stopped BEFORE the build (B-114). `mvn clean` deletes target\classes, which is
REM what a running app loads its classes from; cleaning first broke a live app on 6 Nov 2026
REM (B-174's hazard). The cost: a build that fails leaves no app running, and says so in this log.
call :freeport >> "%LOG%" 2>&1
call :build >> "%LOG%" 2>&1
if errorlevel 1 exit /b 1

REM Step 3 deliberately runs outside any redirect of ours. The JVM's own console goes to nul
REM as before; logback initialises early enough that a boot failure still reaches
REM logs\trading-app.log.
start "Intraday Trading App" /B mvn spring-boot:run > nul 2>&1
>> "%LOG%" echo [Step 3] Launch issued at %TIME%. App log: logs\trading-app.log

REM Step 4: did it come up? A short-lived PowerShell in its own redirect (it exits, so it holds
REM the log only while it runs). Waits up to 5 minutes for the app JVM to listen on 8080 and logs
REM its PID, or an ERROR line, so a failed boot names itself here (B-114).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\app-process.ps1" -Action WaitListen -WaitSeconds 300 >> "%LOG%" 2>&1
if errorlevel 1 exit /b 1
exit /b 0

:build
echo.
echo ========================================
echo  Intraday Trading App - Start Script
echo  Run at %DATE% %TIME%
echo ========================================
echo.

REM Credentials live OUTSIDE this repo, in %USERPROFILE%\.intraday\application.yml.
REM Spring Boot loads that directory in addition to the packaged config, so the values
REM there fill in the ${VAR:} placeholders in src/main/resources/application.yml.
REM Nothing secret is stored in this repository.
set "SPRING_CONFIG_ADDITIONAL_LOCATION=file:///%USERPROFILE:\=/%/.intraday/"
echo [Config] Credentials location: %SPRING_CONFIG_ADDITIONAL_LOCATION%
echo [Config] JAVA_HOME=%JAVA_HOME%
echo.

REM A failed build is retried twice (B-114). The only `mvn clean` failure captured was a file lock
REM under target\ that cleared in 32 s. The wait uses ping because `timeout` errors when there is
REM no console, which is how Task Scheduler runs this script.
set /a ATTEMPT=1
:build_try
echo [Step 1] Cleaning and compiling the project (attempt %ATTEMPT% of 3) at %TIME%...
call mvn clean compile
if not errorlevel 1 goto build_ok
echo [WARN] Build attempt %ATTEMPT% failed.
if %ATTEMPT% geq 3 (
    echo [ERROR] Build failed 3 times. Aborting: no app is running now.
    exit /b 1
)
set /a ATTEMPT+=1
echo [Step 1] Waiting 15 s before retrying...
ping -n 16 127.0.0.1 >nul
goto build_try
:build_ok
echo [Step 1] Build successful.
exit /b 0

:freeport
echo.
echo [Step 2] Checking for process on port 8080...
for /f "tokens=5" %%a in ('netstat -aon ^| findstr ":8080 " ^| findstr "LISTENING"') do (
    echo Found process %%a on port 8080. Stopping it...
    taskkill /PID %%a /F
)
REM Also stop the app JVM when it is alive but NOT listening (booting, hung, failed to bind),
REM and the Maven launcher and its cmd wrapper, which outlive the app they started and hold the
REM project's target\ directory. The helper is shared with stop-app.bat so the two scripts
REM recognise the app the same way, and it logs each PID with its start time (B-114).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\app-process.ps1" -Action Stop
echo [Step 2] Port 8080 is free.
exit /b 0
