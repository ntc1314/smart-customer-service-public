@echo off
setlocal
title SCS - Uninstall Auto-Start

echo Removing SCS auto-start scheduled task...
echo.
schtasks /delete /tn "SCS-AutoStart" /f
if errorlevel 1 (
    echo [WARN] Task not found or could not be removed.
) else (
    echo [OK] Auto-start removed. The stack will no longer start on its own.
)
echo.
pause
exit /b 0
