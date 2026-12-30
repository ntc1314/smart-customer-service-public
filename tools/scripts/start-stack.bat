@echo off
setlocal
cd /d "%~dp0\..\.."

REM ---------- mode: manual (double-click) vs headless (scheduled auto-start) ----------
set HEADLESS=0
if /i "%~1"=="auto" set HEADLESS=1
if not %HEADLESS%==1 title SCS - Start Stack

echo ==========================================
echo  Smart Customer Service - START stack
echo ==========================================
echo.

REM ---------- Step 0: check tools + Docker daemon ----------
where docker >nul 2>&1
if errorlevel 1 goto :nodocker
where docker-compose >nul 2>&1
if errorlevel 1 goto :nocompose

echo [0/4] Checking Docker daemon...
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

REM ---------- start: ONE command; compose health-gates the order ----------
REM (mysql/redis -> nacos -> rest). No fixed sleeps needed; compose waits
REM for each dependency to be healthy before starting the next layer.
echo Starting all services [compose waits for health automatically]...
docker-compose --profile full up -d
docker-compose ps

if %HEADLESS%==1 (
    echo.
    echo [auto] Stack ensured. Watching Docker: if you quit and re-open
    echo        Docker Desktop, the stack comes back up by itself.
    goto :watch
)

echo.
echo Note: if you changed backend code, run this FIRST:
echo    mvn clean package -DskipTests
echo    docker-compose --profile full up -d --build
echo.
goto :done

REM ============ headless watcher: auto-recover after a Docker quit/restart ============
:watch
ping -n 11 127.0.0.1 >nul
docker info >nul 2>&1
if errorlevel 1 (
    echo [auto] Docker stopped. Waiting for it to come back...
    goto :waitdocker
)
goto :watch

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
if %HEADLESS%==1 exit /b 0
pause
exit /b 0
