@echo off
setlocal
set "LOG=%~dp0logs\stop-app.log"
if not exist "%~dp0logs" mkdir "%~dp0logs"
REM Logged since B-114/B-203: the 15:45 stop task used to leave no trace, so "did the app stop,
REM and which process was it" could not be answered afterwards. Each run appends; the console
REM gets a one-line pointer. Nothing here launches a long-lived child, so one redirect is safe.
call :stop >> "%LOG%" 2>&1
set "RC=%ERRORLEVEL%"
echo Stop script finished with code %RC%. Details: logs\stop-app.log
exit /b %RC%

:stop
echo.
echo ========================================
echo  Intraday Trading App - Stop Script
echo  Run at %DATE% %TIME%
echo ========================================

echo Checking for process on port 8080...
set "found=0"
for /f "tokens=5" %%a in ('netstat -aon ^| findstr ":8080 " ^| findstr "LISTENING"') do (
    set "found=1"
    echo Found process %%a on port 8080. Stopping it...
    taskkill /PID %%a /F
)
if "%found%"=="0" (
    echo No process found running on port 8080.
)

REM Also the app JVM when it is alive but not listening, and the Maven launcher that outlives it.
REM Same helper as start-app.bat, so the two scripts recognise the app the same way (B-114).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\app-process.ps1" -Action Stop
echo Stop script done at %TIME%.
exit /b 0
