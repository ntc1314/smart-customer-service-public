@echo off
setlocal enabledelayedexpansion
title SCS - Clean frontend build backups
cd /d "%~dp0..\..\frontend"

if not exist "index.html" (
  echo [ERROR] frontend folder not found.
  pause
  exit /b 1
)

echo ==================================================
echo   Clean frontend build backups
echo.
echo   DELETE : dist_old_*   dist_trashme*
echo   KEEP   : dist  (Docker nginx mounts it)
echo            src, node_modules, config files
echo ==================================================
echo.
echo Folders that will be deleted:
echo.
set cnt=0
for /d %%d in (dist_old_*) do ( echo    %%d & set /a cnt+=1 )
for /d %%d in (dist_trashme*) do ( echo    %%d & set /a cnt+=1 )
echo.
echo Total: !cnt! folders
echo.
set /p CONFIRM=Delete them now? [Y/N]: 
if /i not "!CONFIRM!"=="Y" goto cancel

for /d %%d in (dist_old_*) do rd /s /q "%%d" 2>nul
for /d %%d in (dist_trashme*) do rd /s /q "%%d" 2>nul
del /q vite.config.js.timestamp-*.mjs 2>nul
del /q vite-local.*.log 2>nul

echo.
echo Done. Remaining folders:
echo.
for /d %%d in (*) do echo    %%d
echo.
echo ------------------------------------------------
echo  Next build: cd frontend ^&^& npm run build
echo ------------------------------------------------
pause
exit /b 0

:cancel
echo.
echo Cancelled. Nothing was deleted.
pause
exit /b 0
