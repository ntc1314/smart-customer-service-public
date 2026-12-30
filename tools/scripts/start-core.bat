@echo off
setlocal
cd /d "%~dp0\..\.."
title SCS - Start Core (no monitoring)

echo ==========================================
echo  Smart Customer Service - START CORE
echo  Core only: mysql redis nacos + 7 services + nginx
echo  Monitoring skipped: grafana loki promtail zipkin sentinel
echo ==========================================
echo.

where docker >nul 2>&1
if errorlevel 1 goto :nodocker
where docker-compose >nul 2>&1
if errorlevel 1 goto :nocompose

echo [0/2] Checking Docker daemon...
:waitdocker
docker info >nul 2>&1
if errorlevel 1 (
    echo        Docker daemon is NOT running.
    echo        Please start Docker Desktop, then wait.
    echo        Retrying in 10s... [Ctrl+C to abort]
    ping -n 11 127.0.0.1 >nul
    goto waitdocker
)
echo        OK - Docker daemon is ready.
echo.

echo Stopping any monitoring containers from a previous full run...
docker-compose --profile full stop grafana loki promtail zipkin sentinel-dashboard >nul 2>&1

echo Starting core services [compose waits for health automatically]...
docker-compose up -d
docker-compose ps

echo.
echo Core stack is up (12 containers). Monitoring skipped.
echo To start everything including monitoring, run start-stack.bat
echo.
goto :done

:nodocker
echo.
echo [ERROR] "docker" command not found in PATH.
echo         Install / start Docker Desktop, then reopen this script.
echo.
goto :done

:nocompose
echo.
echo [ERROR] "docker-compose" command not found in PATH.
echo         Docker Desktop normally provides it. Check your PATH.
echo.
goto :done

:done
echo.
pause
exit /b 0
