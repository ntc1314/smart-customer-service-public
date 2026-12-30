@echo off
setlocal
cd /d "%~dp0\..\.."
title SCS - Stop Stack

echo ==========================================
echo  Smart Customer Service - STOP stack
echo ==========================================
echo.
echo Step 1/3: Stopping all containers [releases Docker holds on WSL]...
echo.

where docker-compose >nul 2>&1
if errorlevel 1 goto :nocompose

docker-compose --profile full stop

echo.
echo ==========================================
echo  Containers stopped. Current state:
echo ==========================================
echo.
docker-compose ps

echo.
echo Step 2/3: Quitting Docker Desktop [frees WSL distros]...
taskkill /F /T /IM "Docker Desktop.exe" >nul 2>&1
taskkill /F /IM "com.docker.backend" >nul 2>&1
taskkill /F /IM "com.docker.proxy" >nul 2>&1
taskkill /F /IM "docker.exe" >nul 2>&1
echo        Waiting 10s for WSL to release...
ping -n 11 127.0.0.1 >nul

echo.
echo Step 3/3: Shutting down WSL [fully releases CPU + RAM]...
echo          (If this hangs for ^>30s: Ctrl+C, then Task Manager
echo           -^> end wsl.exe and wslservice.exe)
wsl --shutdown

echo.
echo ==========================================
echo  Done. Stack stopped, WSL fully released.
echo ==========================================
echo.
pause
exit /b 0

:nocompose
echo.
echo [ERROR] "docker-compose" command not found in PATH.
echo         Start Docker Desktop, then reopen this script.
echo.
pause
exit /b 0
