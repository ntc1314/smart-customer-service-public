@echo off
setlocal enabledelayedexpansion

REM ============================================================
REM   Smart Customer Service - Safe staged rebuild
REM   PURE ASCII on purpose (avoids cmd codepage issues).
REM
REM   Why this file exists:
REM     - 'timeout' reads the console input buffer. If you PASTE a
REM       multi-line command block into cmd, timeout instantly "sees a
REM       key", aborts at 0s and eats the rest of the pasted lines.
REM     - Fix: put the commands in a .bat (done) and use
REM       'ping -n N+1 127.0.0.1 >nul' for waiting. ping never reads stdin.
REM     - Also: %%f is required inside .bat (%f only works interactively).
REM
REM   Toggle stages below: 1 = run, 0 = skip
REM ============================================================

set DO_MVN=1
set DO_FRONTEND=1
set DO_SQL=0
set DO_BUILD=1

cd /d "%~dp0\..\.."
echo Project dir: %CD%
echo.

REM ---- Precheck: docker engine alive ----
docker info >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Docker engine not running. Start Docker Desktop first.
    pause
    exit /b 1
)
echo [OK] Docker engine ready
echo.

REM ---- Step 0: free jars locked by locally-run java processes ----
REM   A host-side java holding target\*.jar makes mvn repackage fail with
REM   'Unable to rename ...jar'. Containers are NOT affected by this.
echo [0/6] Freeing jars held by local java processes ...
for /f "tokens=1" %%p in ('jps -l 2^>nul ^| findstr /i "com.smart. service-1.0.0.jar"') do (
    echo   killing local java PID %%p
    taskkill /PID %%p /F >nul 2>&1
)
echo [OK] jars free
echo.

REM ---- Step 1: Maven build (skip if you only changed frontend) ----
if "%DO_MVN%"=="1" (
    echo [1/6] Building Java modules ...
    call mvn clean package -DskipTests -T 1C
    if errorlevel 1 (
        echo.
        echo [ERROR] Maven build failed. Fix the code and re-run.
        pause
        exit /b 1
    )
    echo [OK] Maven build succeeded
) else (
    echo [1/6] Skipped (DO_MVN=0)
)
echo.

REM ---- Step 2: frontend build ----
REM   nginx mounts ./frontend/dist as a read-only volume, so a rebuild of
REM   dist is enough - no image rebuild / container restart needed.
if "%DO_FRONTEND%"=="1" (
    echo [2/6] Building frontend ...
    pushd frontend
    call npm run build
    set RC=!errorlevel!
    popd
    if not "!RC!"=="0" (
        echo.
        echo [ERROR] npm run build failed.
        pause
        exit /b 1
    )
    echo [OK] frontend/dist rebuilt
) else (
    echo [2/6] Skipped (DO_FRONTEND=0)
)
echo.

REM ---- Step 3: SQL migrations ----
REM   V3 V4 V5 V6 V7 V8 V10 are already mounted in docker-compose.yml under
REM   /docker-entrypoint-initdb.d/, which only runs when the mysql data
REM   volume is FIRST created. Your volume already exists, so they already
REM   ran. Do NOT blanket-loop the whole folder:
REM     - it is useless (all scripts are idempotent, nothing changes)
REM     - 'for' sorts lexicographically, so V10 runs BEFORE V3..V9
REM   Only run a script that is new AND not mounted in compose.
REM   V9 is not mounted in compose but was already applied by hand on
REM   2026-08-31 (chat_session.skill_group / last_message_time exist),
REM   so it is left here as a TEMPLATE - replace with your new script.
REM   Reminder: if you ever run 'docker-compose down -v', V9 will NOT be
REM   replayed automatically. Mount it in docker-compose.yml (10-V9.sql).
if "%DO_SQL%"=="1" (
    echo [3/6] Applying new migration ...
    docker exec -i scs-mysql mysql -uroot -proot123 < sql\migration\V9__chat_session_skill_group_idle.sql
    if errorlevel 1 (
        echo.
        echo [ERROR] Migration failed. See output above.
        pause
        exit /b 1
    )
    echo [OK] migration applied
) else (
    echo [3/6] Skipped (DO_SQL=0)
)
echo.

REM ---- Step 4: bake jars into images ----
REM   Dockerfile does: COPY service-xxx/target/service-xxx-1.0.0.jar app.jar
REM   so this MUST run after step 1.
if "%DO_BUILD%"=="1" (
    echo [4/6] docker-compose build ...
    docker-compose build
    if errorlevel 1 (
        echo.
        echo [ERROR] Image build failed.
        pause
        exit /b 1
    )
    echo [OK] images rebuilt
) else (
    echo [4/6] Skipped (DO_BUILD=0)
)
echo.

REM ---- Step 5: stop services, let Nacos recover ----
REM   Restarting 7 JVMs at once floods Nacos with registrations and it
REM   collapses (43s health checks, code 000). Stop all, wait, then
REM   start in small batches.
echo [5/6] Stopping services ...
docker-compose stop service-gateway service-auth service-staff service-workorder service-customer service-chat service-ai
echo      waiting 75s for Nacos to settle ...
ping -n 76 127.0.0.1 >nul
echo [OK] Nacos should be idle now
echo.

REM ---- Step 6: start in batches ----
echo [6/6] Starting services in batches ...
docker-compose up -d service-auth
echo      batch 1 up, waiting 30s ...
ping -n 31 127.0.0.1 >nul

docker-compose up -d service-staff service-customer
echo      batch 2 up, waiting 30s ...
ping -n 31 127.0.0.1 >nul

docker-compose up -d service-chat service-ai service-workorder
echo      batch 3 up, waiting 30s ...
ping -n 31 127.0.0.1 >nul

docker-compose up -d service-gateway nginx
echo      gateway up, waiting 40s ...
ping -n 41 127.0.0.1 >nul
echo.

docker-compose ps
echo.
echo =========================================
echo   Rebuild finished
echo =========================================
echo.
echo Tips:
echo   - Nacos console : http://localhost:18848/nacos  (nacos/nacos)
echo   - App frontend  : http://localhost:18000
echo   - Live logs     : docker-compose logs -f ^<service^>
echo   - Changed auth/JWT code? Clear browser localStorage and re-login.
echo   - Changed ONLY frontend? Set DO_MVN=0 DO_BUILD=0 DO_SQL=0,
echo     run npm run build, then just refresh the browser.
echo.
pause
