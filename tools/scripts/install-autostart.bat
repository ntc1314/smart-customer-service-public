@echo off
setlocal
cd /d "%~dp0"
title SCS - Install Auto-Start

echo ==========================================
echo  Register Windows Task Scheduler auto-start
echo  (brings up the SCS stack when Docker is ready)
echo ==========================================
echo.

set "LAUNCHER=%~dp0start-stack.bat"
set "WATCHER=%~dp0start-watcher.bat"

schtasks /create /tn "SCS-AutoStart" /tr "\"%WATCHER%\"" /sc onlogon /rl limited /f
if errorlevel 1 (
    echo [ERROR] Could not create the task. Try right-click -^> Run as administrator.
    pause
    exit /b 1
)

echo.
echo Launching the watcher now so it takes effect immediately...
start "" /min "%WATCHER%"

echo.
echo [OK] Auto-start registered and watching.
echo      - Now: just start Docker Desktop, the stack comes up by itself.
echo      - After you quit and re-open Docker, the stack auto-recovers.
echo      - At every logon the watcher also starts automatically.
echo.
echo      To remove it later: run uninstall-autostart.bat
echo.
pause
exit /b 0
